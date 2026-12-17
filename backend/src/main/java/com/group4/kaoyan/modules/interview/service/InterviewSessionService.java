package com.group4.kaoyan.modules.interview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.mybatis.EntityTimestamps;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.interview.dto.InterviewAnalyzeMessage;
import com.group4.kaoyan.modules.interview.dto.SessionCreatedView;
import com.group4.kaoyan.modules.interview.dto.SessionDetailView;
import com.group4.kaoyan.modules.interview.dto.SessionListRow;
import com.group4.kaoyan.modules.interview.dto.SessionPageView;
import com.group4.kaoyan.modules.interview.dto.SessionStatusView;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.entity.InterviewReport;
import com.group4.kaoyan.modules.interview.entity.InterviewSession;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewReportMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewSessionMapper;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 复试面试会话：创建 → 绑定媒体 → 发起分析 → 查询详情/列表，以及消费者使用的失败收口。
 *
 * <p>与拍照搜题同一套范式：发起分析必须与 sys_async_task + sys_message_outbox
 * 在同一个本地事务里落库，由 OutboxPublisherJob 异步投递到
 * {@code kaoyan.direct / interview.analyze.task}，避免「状态改了消息没发」的僵尸会话。</p>
 *
 * <p>归属语义（契约冻结）：会话不存在 → 404；存在但不是本人 → 403。
 * 状态机全部条件 UPDATE：CREATED 直接 analyze、FINISHED 再 analyze 都是 409；
 * 已是 ANALYZING 时重复 analyze 幂等返回当前状态，不启动第二条任务。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InterviewSessionService {

    /** sys_async_task.task_type：复试作答分析。 */
    public static final String TASK_TYPE = "INTERVIEW_ANALYZE";
    /** sys_async_task.biz_type：业务对象是面试会话，biz_id = sessionId。 */
    public static final String BIZ_TYPE = "INTERVIEW_SESSION";
    /** Outbox 消息类型。 */
    public static final String MESSAGE_TYPE = "INTERVIEW_ANALYZE_TASK";
    /** Outbox bizKey 前缀（消费者幂等键同构）。 */
    public static final String BIZ_KEY_PREFIX = "INTERVIEW:";

    /** 媒体上限 200MB（契约冻结）。 */
    static final long MAX_MEDIA_SIZE = 200L * 1024 * 1024;
    static final int MIN_DURATION_SECONDS = 1;
    static final int MAX_DURATION_SECONDS = 600;
    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;

    private static final DateTimeFormatter TASK_NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final InterviewSessionMapper sessionMapper;
    private final InterviewQuestionMapper questionMapper;
    private final InterviewReportMapper reportMapper;
    private final AsyncTaskMapper asyncTaskMapper;
    private final OutboxMapper outboxMapper;
    private final FileService fileService;
    private final ObjectMapper objectMapper;

    // ============ 创建会话 ============

    @Transactional(rollbackFor = Exception.class)
    public SessionCreatedView create(Long userId, Long questionId) {
        if (questionId == null) {
            throw new BizException(400, "questionId 不能为空");
        }
        InterviewQuestion question = questionMapper.selectPublishedById(questionId);
        if (question == null) {
            throw new BizException(404, "题目不存在或未发布");
        }
        InterviewSession session = new InterviewSession();
        session.setUserId(userId);
        session.setQuestionId(question.getId());
        session.setStatus(InterviewSession.STATUS_CREATED);
        LocalDateTime now = LocalDateTime.now();
        session.setStartedAt(now);
        EntityTimestamps.fillOnInsert(session);
        sessionMapper.insert(session);
        log.info("复试会话已创建 sessionId={} questionId={}", session.getId(), question.getId());
        return new SessionCreatedView(session.getId(), snapshotOf(question));
    }

    // ============ 绑定媒体 ============

    @Transactional(rollbackFor = Exception.class)
    public SessionStatusView bindMedia(Long userId, Long sessionId, Long fileId, Integer durationSeconds) {
        if (fileId == null) {
            throw new BizException(400, "fileId 不能为空");
        }
        if (durationSeconds == null || durationSeconds < MIN_DURATION_SECONDS
                || durationSeconds > MAX_DURATION_SECONDS) {
            throw new BizException(400, "作答时长需在 " + MIN_DURATION_SECONDS + "~"
                    + MAX_DURATION_SECONDS + " 秒之间");
        }
        requireOwned(userId, sessionId);

        // 文件归属 + READY（getOwned 对非本人/不存在一律 404，与 requireReadyFile 同语义）
        FileObject file = fileService.getOwned(userId, fileId);
        if (!"READY".equals(file.getStatus())) {
            throw new BizException(409, "文件不可用：" + file.getStatus());
        }
        String contentType = file.getContentType();
        if (contentType == null
                || !(contentType.startsWith("audio/") || contentType.startsWith("video/"))) {
            throw new BizException(415, "只接受音频或视频文件（audio/* 或 video/*）");
        }
        if (file.getFileSize() != null && file.getFileSize() > MAX_MEDIA_SIZE) {
            throw new BizException(413, "媒体文件超过 200MB 上限");
        }

        int updated = sessionMapper.bindMedia(sessionId, userId, fileId,
                durationSeconds, LocalDateTime.now());
        if (updated == 0) {
            // CREATED → UPLOADED 条件更新失败：已绑定过 / 状态已前进
            throw new BizException(409, "当前状态不允许绑定媒体，请勿重复提交");
        }
        log.info("复试会话已绑定媒体 sessionId={} fileId={} durationSeconds={}",
                sessionId, fileId, durationSeconds);
        return new SessionStatusView(sessionId, InterviewSession.STATUS_UPLOADED);
    }

    // ============ 发起分析 ============

    /**
     * UPLOADED → ANALYZING，同事务写 sys_async_task + sys_message_outbox。
     *
     * <p>幂等语义（契约冻结）：已是 ANALYZING 直接返回当前状态（200），
     * 不启动第二条任务；FINISHED 返回 409；CREATED（还没传媒体）返回 409。
     * FAILED 允许再次发起——vision-service 挂掉导致分析失败后，恢复服务重试同一条链路。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public SessionStatusView analyze(Long userId, Long sessionId) {
        InterviewSession session = requireOwned(userId, sessionId);
        if (InterviewSession.STATUS_ANALYZING.equals(session.getStatus())) {
            log.info("复试分析已在进行中，幂等返回 sessionId={}", sessionId);
            return new SessionStatusView(sessionId, InterviewSession.STATUS_ANALYZING);
        }
        if (InterviewSession.STATUS_FINISHED.equals(session.getStatus())) {
            throw new BizException(409, "该会话已完成分析，请查看报告");
        }
        if (InterviewSession.STATUS_CREATED.equals(session.getStatus())) {
            throw new BizException(409, "请先上传作答媒体再发起分析");
        }

        // UPLOADED / FAILED → ANALYZING：条件 UPDATE，并发第二个请求改不动行
        if (sessionMapper.startAnalyze(sessionId) == 0) {
            throw new BizException(409, "会话状态已变化，请刷新后重试");
        }

        FileObject file = fileService.getOwned(userId, session.getMediaFileId());

        AsyncTask task = new AsyncTask();
        task.setTaskNo(buildTaskNo());
        task.setTaskType(TASK_TYPE);
        task.setBizType(BIZ_TYPE);
        task.setBizId(sessionId);
        task.setUserId(userId);
        task.setStatus(AsyncTask.STATUS_PENDING);
        task.setProgress(0);
        task.setRetryCount(0);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sessionId", sessionId);
        payload.put("fileId", file.getId());
        payload.put("objectKey", file.getObjectKey());
        payload.put("bucketName", file.getBucketName());
        payload.put("contentType", file.getContentType());
        task.setPayloadJson(payload);
        EntityTimestamps.fillOnInsert(task);
        asyncTaskMapper.insert(task);

        InterviewAnalyzeMessage message = new InterviewAnalyzeMessage();
        message.setTaskId(task.getId());
        message.setSessionId(sessionId);
        message.setUserId(userId);

        MessageOutbox outbox = new MessageOutbox();
        outbox.setEventId(UUID.randomUUID().toString().replace("-", ""));
        outbox.setExchangeName(RabbitTopologyConfig.EXCHANGE);
        outbox.setRoutingKey(RabbitTopologyConfig.INTERVIEW_ANALYZE_ROUTING_KEY);
        outbox.setMessageType(MESSAGE_TYPE);
        outbox.setBizKey(BIZ_KEY_PREFIX + task.getId());
        outbox.setPayloadJson(message);
        outbox.setStatus(MessageOutbox.STATUS_PENDING);
        outbox.setRetryCount(0);
        EntityTimestamps.fillOnInsert(outbox);
        outboxMapper.insert(outbox);

        log.info("复试分析已排队 sessionId={} taskId={}", sessionId, task.getId());
        return new SessionStatusView(sessionId, InterviewSession.STATUS_ANALYZING);
    }

    // ============ 查询 ============

    public SessionDetailView detail(Long userId, Long sessionId) {
        InterviewSession session = requireOwned(userId, sessionId);
        InterviewQuestion question = questionMapper.selectById(session.getQuestionId());
        InterviewReport report = InterviewSession.STATUS_FINISHED.equals(session.getStatus())
                ? reportMapper.selectBySessionId(sessionId) : null;
        return new SessionDetailView(
                session.getId(),
                session.getQuestionId(),
                question == null ? null : snapshotOf(question),
                session.getStatus(),
                session.getDurationSeconds(),
                session.getFailReason(),
                SessionDetailView.offset(session.getStartedAt()),
                SessionDetailView.offset(session.getSubmittedAt()),
                SessionDetailView.offset(session.getCreateTime()),
                report == null ? null : toReportView(report));
    }

    public SessionPageView list(Long userId, Integer page, Integer size) {
        int safePage = page == null || page < 1 ? 1 : page;
        int safeSize = size == null || size < 1 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        long total = sessionMapper.countByUser(userId);
        List<SessionListRow> rows = sessionMapper.selectPageByUser(userId,
                (safePage - 1) * safeSize, safeSize);
        List<SessionPageView.SessionItemView> items = new ArrayList<>();
        for (SessionListRow row : rows) {
            items.add(SessionPageView.SessionItemView.of(row.getId(), row.getQuestionId(),
                    summarize(row.getQuestionContent()), row.getStatus(),
                    row.getSubmittedAt(), row.getCreateTime()));
        }
        return new SessionPageView(items, total);
    }

    // ============ 消费者收口 ============

    /** 消费者使用：重试耗尽后把会话置 FAILED，fail_reason 截断 500 字（列宽）。 */
    public void markSessionFailed(Long sessionId, String reason) {
        if (sessionId == null) {
            return;
        }
        String brief = reason == null ? "分析失败"
                : (reason.length() <= 500 ? reason : reason.substring(0, 500));
        sessionMapper.markFailed(sessionId, brief);
    }

    // ============ 内部工具 ============

    /** 归属校验：不存在 404，非本人 403（契约与图片题的「一律 404」不同，此处按冻结契约执行）。 */
    InterviewSession requireOwned(Long userId, Long sessionId) {
        if (sessionId == null) {
            throw new BizException(400, "sessionId 不能为空");
        }
        InterviewSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new BizException(404, "会话不存在");
        }
        if (!session.getUserId().equals(userId)) {
            throw new BizException(403, "无权访问该会话");
        }
        return session;
    }

    private static SessionCreatedView.QuestionSnapshot snapshotOf(InterviewQuestion question) {
        return new SessionCreatedView.QuestionSnapshot(
                question.getId(), question.getContent(), question.getCategory(),
                question.getPrepareSeconds(), question.getAnswerSeconds());
    }

    private SessionDetailView.ReportView toReportView(InterviewReport report) {
        return new SessionDetailView.ReportView(
                SessionDetailView.scale2(report.getTotalScore()),
                new SessionDetailView.DimensionsView(
                        SessionDetailView.scale2(report.getLogicScore()),
                        SessionDetailView.scale2(report.getCompletenessScore()),
                        SessionDetailView.scale2(report.getExpressionScore()),
                        SessionDetailView.scale2(report.getProfessionalScore())),
                report.getTranscript(),
                report.getSentenceFeedback(),
                suggestionsOf(report.getSuggestions()),
                new SessionDetailView.MetricsView(
                        report.getSpeakRate(), report.getFillerCount(), report.getLongPauseCount()),
                report.getModelName());
    }

    /** suggestions 是 JSON 列，读回来是 List<Object>；统一转 List<String>，脏数据跳过。 */
    private List<String> suggestionsOf(Object raw) {
        List<String> result = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        } else if (raw instanceof String text && !text.isBlank()) {
            try {
                Object parsed = objectMapper.readValue(text, Object.class);
                if (parsed instanceof List<?> list) {
                    for (Object item : list) {
                        if (item != null) {
                            result.add(String.valueOf(item));
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("报告建议解析失败：{}", e.getClass().getSimpleName());
            }
        }
        return result;
    }

    /** 列表里的题目内容做摘要截断，不带报告全文。 */
    private static String summarize(String content) {
        if (content == null) {
            return null;
        }
        return content.length() <= 60 ? content : content.substring(0, 60) + "…";
    }

    private static String buildTaskNo() {
        return TASK_TYPE + "-" + LocalDateTime.now().format(TASK_NO_FORMAT) + "-"
                + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000));
    }

    /** payload_json 读回来可能是字符串（MyBatis 不自动转 Map），统一在这里解析。 */
    Map<String, Object> payloadMap(AsyncTask task) {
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
}
