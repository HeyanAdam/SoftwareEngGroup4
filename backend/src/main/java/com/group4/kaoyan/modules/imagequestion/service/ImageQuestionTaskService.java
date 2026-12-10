package com.group4.kaoyan.modules.imagequestion.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.mybatis.EntityTimestamps;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.imagequestion.dto.ImageQuestionTaskMessage;
import com.group4.kaoyan.modules.imagequestion.dto.ImageQuestionTaskView;
import com.group4.kaoyan.modules.imagequestion.mapper.ImageQuestionTaskMapper;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.entity.MessageOutbox;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 拍照搜题识别任务：创建、查询、重试、取消，以及消费者使用的状态收口。
 *
 * <p>创建必须与 Outbox 在同一个本地事务里：任务落库但消息没发出去，
 * 会出现“前端一直排队、后台永远不处理”的僵尸任务。</p>
 *
 * <p>所有查询都带 {@code user_id} 条件，越权与不存在都返回 404，
 * 不通过“403/404 差异”泄露别人的任务是否存在。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImageQuestionTaskService {

    public static final String MESSAGE_TYPE = "IMAGE_QUESTION_TASK";
    public static final String SCENE = "QUESTION_IMAGE";
    public static final int MAX_EXTRA_QUESTION = 500;
    private static final int MAX_RETRY = 5;
    private static final DateTimeFormatter TASK_NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ImageQuestionTaskMapper taskMapper;
    private final AsyncTaskMapper asyncTaskMapper;
    private final OutboxMapper outboxMapper;
    private final FileService fileService;
    private final ObjectMapper objectMapper;

    /** 创建结果：与冻结契约一致，只回 taskId + 状态。 */
    public record Created(Long taskId, String status) {
    }

    @Transactional(rollbackFor = Exception.class)
    public Created create(Long userId, Long fileId, String extraQuestion) {
        if (fileId == null) {
            throw new BizException(400, "fileId 不能为空");
        }
        FileObject file = fileService.getOwned(userId, fileId);
        if (!"READY".equals(file.getStatus())) {
            throw new BizException(409, "图片不可用：" + file.getStatus());
        }
        if (!SCENE.equals(file.getScene())) {
            throw new BizException(400, "该文件不是题目图片");
        }
        String extra = normalizeExtra(extraQuestion);

        AsyncTask task = new AsyncTask();
        task.setTaskNo(buildTaskNo());
        task.setTaskType(AsyncTask.TYPE_IMAGE_QUESTION);
        task.setBizType(AsyncTask.BIZ_IMAGE_QUESTION);
        task.setUserId(userId);
        task.setStatus(AsyncTask.STATUS_PENDING);
        task.setProgress(0);
        task.setRetryCount(0);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("fileId", file.getId());
        payload.put("extraQuestion", extra);
        payload.put("objectKey", file.getObjectKey());
        payload.put("bucketName", file.getBucketName());
        payload.put("contentType", file.getContentType());
        payload.put("imageSize", file.getFileSize());
        task.setPayloadJson(payload);
        EntityTimestamps.fillOnInsert(task);
        asyncTaskMapper.insert(task);
        // biz_id = 任务自身 id，任务创建后才能确定
        task.setBizId(task.getId());
        asyncTaskMapper.updateBizId(task.getId(), task.getId());

        ImageQuestionTaskMessage message = new ImageQuestionTaskMessage();
        message.setTaskId(task.getId());
        message.setUserId(userId);
        message.setFileId(file.getId());
        message.setExtraQuestion(extra);
        enqueue(task.getId(), message);
        log.info("图片题任务已创建 taskId={} fileId={}", task.getId(), file.getId());
        return new Created(task.getId(), "QUEUED");
    }

    public ImageQuestionTaskView get(Long userId, Long taskId) {
        AsyncTask task = requireOwned(userId, taskId);
        return toView(task);
    }

    /** 失败任务重试：只有 FAILED 且 retryable 才允许，重置为 QUEUED 并重新投递。 */
    @Transactional(rollbackFor = Exception.class)
    public Created retry(Long userId, Long taskId) {
        AsyncTask task = requireOwned(userId, taskId);
        if (!AsyncTask.STATUS_FAILED.equals(task.getStatus())) {
            throw new BizException(409, "只有失败的任务可以重试，当前状态：" + task.getStatus());
        }
        if (!isRetryable(task)) {
            throw new BizException(409, "该任务不支持重试，请更换图片后重新识别");
        }
        if (taskMapper.requeue(taskId) == 0) {
            throw new BizException(409, "任务正在处理，请勿重复提交");
        }
        ImageQuestionTaskMessage message = new ImageQuestionTaskMessage();
        message.setTaskId(taskId);
        message.setUserId(userId);
        message.setFileId(fileIdOf(task));
        message.setExtraQuestion(extraOf(task));
        enqueue(taskId, message);
        log.info("图片题任务重新排队 taskId={}", taskId);
        return new Created(taskId, "QUEUED");
    }

    /** 取消：只有排队中/处理中允许，其余状态返回 409。 */
    public void cancel(Long userId, Long taskId) {
        AsyncTask task = requireOwned(userId, taskId);
        if (!AsyncTask.STATUS_PENDING.equals(task.getStatus())
                && !AsyncTask.STATUS_RETRY_WAIT.equals(task.getStatus())
                && !AsyncTask.STATUS_RUNNING.equals(task.getStatus())) {
            throw new BizException(409, "当前状态不允许取消：" + task.getStatus());
        }
        if (asyncTaskMapper.cancel(taskId) == 0) {
            throw new BizException(409, "任务已结束，无法取消");
        }
    }

    /** 消费者使用：失败后按指数退避安排重试，返回是否还会重试。 */
    public boolean markRetry(Long taskId, String error) {
        return asyncTaskMapper.scheduleRetry(taskId, brief(error),
                LocalDateTime.now().plusSeconds(30)) > 0;
    }

    /** 消费者使用：终态失败，把 retryable 写进 result_json 供前端决定是否给重试按钮。 */
    public void markFailed(Long taskId, String error, boolean retryable) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("retryable", retryable);
        asyncTaskMapper.finish(taskId, AsyncTask.STATUS_FAILED, result, brief(error));
    }

    public void markSucceeded(Long taskId, QuestionVisionClient.Recognition recognition) {
        asyncTaskMapper.finish(taskId, AsyncTask.STATUS_SUCCEEDED, recognitionMap(recognition), null);
    }

    public void markProgress(Long taskId, int progress) {
        asyncTaskMapper.markRunning(taskId, progress);
    }

    /**
     * 聊天链路使用：必须是本人、已成功的图片任务。
     * 返回识别结果，供组装引导式 Prompt 与写附件快照。
     */
    public AsyncTask requireSucceededForChat(Long userId, Long taskId) {
        AsyncTask task = requireOwned(userId, taskId);
        if (!AsyncTask.STATUS_SUCCEEDED.equals(task.getStatus())) {
            throw new BizException(409, "图片识别尚未完成，请稍后再发送");
        }
        return task;
    }

    public QuestionVisionClient.Recognition recognitionOf(AsyncTask task) {
        Object result = task.getResultJson();
        if (result == null) {
            return null;
        }
        try {
            if (result instanceof QuestionVisionClient.Recognition recognition) {
                return recognition;
            }
            // result_json 落库后 MyBatis 读回来是字符串，先按 JSON 解析再转 record
            Object tree = result instanceof String text && !text.isBlank()
                    ? objectMapper.readValue(text, Object.class)
                    : result;
            return objectMapper.convertValue(tree, QuestionVisionClient.Recognition.class);
        } catch (Exception e) {
            log.warn("任务 {} 的识别结果无法解析：{}", task.getId(), e.getMessage());
            return null;
        }
    }

    public Long fileIdOf(AsyncTask task) {
        return toLong(payloadMap(task).get("fileId"));
    }

    public String extraOf(AsyncTask task) {
        Object value = payloadMap(task).get("extraQuestion");
        return value == null ? null : String.valueOf(value);
    }

    public Map<String, Object> payloadOf(AsyncTask task) {
        return payloadMap(task);
    }

    /**
     * payload_json 在库里是字符串，MyBatis 读回来不会自动成 Map。
     * 统一在这里解析，避免每个调用点各自判断类型。
     */
    private Map<String, Object> payloadMap(AsyncTask task) {
        Object payload = task.getPayloadJson();
        if (payload == null) {
            return new HashMap<>();
        }
        try {
            Object tree = payload instanceof String text && !text.isBlank()
                    ? objectMapper.readValue(text, Object.class)
                    : payload;
            if (tree instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                map.forEach((k, v) -> copy.put(String.valueOf(k), v));
                return copy;
            }
        } catch (Exception e) {
            log.warn("任务 {} 的载荷无法解析：{}", task.getId(), e.getMessage());
        }
        return new HashMap<>();
    }

    private void enqueue(Long taskId, ImageQuestionTaskMessage message) {
        MessageOutbox outbox = new MessageOutbox();
        outbox.setEventId(UUID.randomUUID().toString().replace("-", ""));
        outbox.setExchangeName(RabbitTopologyConfig.EXCHANGE);
        outbox.setRoutingKey(RabbitTopologyConfig.IMAGE_QUESTION_ROUTING_KEY);
        outbox.setMessageType(MESSAGE_TYPE);
        outbox.setBizKey("IMAGE_QUESTION:" + taskId);
        outbox.setPayloadJson(message);
        outbox.setStatus(MessageOutbox.STATUS_PENDING);
        outbox.setRetryCount(0);
        EntityTimestamps.fillOnInsert(outbox);
        outboxMapper.insert(outbox);
    }

    private AsyncTask requireOwned(Long userId, Long taskId) {
        if (taskId == null) {
            throw new BizException(400, "taskId 不能为空");
        }
        AsyncTask task = taskMapper.selectOwned(taskId, userId, AsyncTask.TYPE_IMAGE_QUESTION);
        if (task == null) {
            throw new BizException(404, "任务不存在");
        }
        return task;
    }

    private ImageQuestionTaskView toView(AsyncTask task) {
        String status = externalStatus(task.getStatus());
        boolean retryable = AsyncTask.STATUS_FAILED.equals(task.getStatus()) && isRetryable(task);
        QuestionVisionClient.Recognition recognition = AsyncTask.STATUS_SUCCEEDED.equals(task.getStatus())
                ? recognitionOf(task) : null;
        return new ImageQuestionTaskView(
                task.getId(),
                status,
                task.getProgress() == null ? 0 : task.getProgress(),
                task.getRetryCount() == null ? 0 : task.getRetryCount(),
                task.getErrorMessage(),
                retryable,
                fileIdOf(task),
                extraOf(task),
                recognition);
    }

    /** 内部状态 → 对外状态：PENDING/RETRY_WAIT → QUEUED，RUNNING → PROCESSING。 */
    static String externalStatus(String internal) {
        if (internal == null) {
            return "QUEUED";
        }
        return switch (internal) {
            case AsyncTask.STATUS_RUNNING -> "PROCESSING";
            case AsyncTask.STATUS_SUCCEEDED -> "SUCCEEDED";
            case AsyncTask.STATUS_FAILED -> "FAILED";
            case AsyncTask.STATUS_CANCELLED -> "CANCELLED";
            default -> "QUEUED";
        };
    }

    private boolean isRetryable(AsyncTask task) {
        Object result = task.getResultJson();
        if (result instanceof Map<?, ?> map && map.get("retryable") != null) {
            return Boolean.parseBoolean(String.valueOf(map.get("retryable")));
        }
        int retryCount = task.getRetryCount() == null ? 0 : task.getRetryCount();
        return retryCount < MAX_RETRY;
    }

    private static Map<String, Object> recognitionMap(QuestionVisionClient.Recognition r) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("subject", r.subject());
        map.put("questionText", r.questionText());
        map.put("formulas", r.formulas());
        map.put("options", r.options());
        map.put("knowledgePoints", r.knowledgePoints());
        map.put("confidence", r.confidence());
        return map;
    }

    private static String normalizeExtra(String extra) {
        if (extra == null) {
            return null;
        }
        String trimmed = extra.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_EXTRA_QUESTION) {
            throw new BizException(400, "补充说明最长 500 字");
        }
        return trimmed;
    }

    private static Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String buildTaskNo() {
        return AsyncTask.TYPE_IMAGE_QUESTION + "-"
                + LocalDateTime.now().format(TASK_NO_FORMAT) + "-"
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    private static String brief(String text) {
        if (text == null) {
            return null;
        }
        return text.length() <= 1000 ? text : text.substring(0, 1000);
    }
}