package com.group4.kaoyan.modules.imagequestion.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.List;
import java.util.Map;

/**
 * 识别任务执行体：取图 → 调视觉端口 → 校验结构 → 写回结果。
 *
 * <p>必须能在 RabbitMQ 监听线程里跑，因此不读取任何登录态，
 * 用户身份全部来自任务载荷。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ImageQuestionTaskHandler {

    private static final int MIN_CONFIDENCE = 0;
    private static final int MAX_CONFIDENCE = 1;
    private static final int MAX_TEXT = 4000;

    private final AsyncTaskMapper asyncTaskMapper;
    private final ImageQuestionTaskService taskService;
    private final QuestionVisionClient visionClient;
    private final FileService fileService;
    private final StorageService storageService;

    public void handle(Long taskId) {
        AsyncTask task = asyncTaskMapper.selectById(taskId);
        if (task == null) {
            throw new BizException(404, "任务不存在：" + taskId);
        }
        if (!AsyncTask.TYPE_IMAGE_QUESTION.equals(task.getTaskType())) {
            throw new BizException(400, "任务类型不是图片题：" + task.getTaskType());
        }
        if (AsyncTask.STATUS_CANCELLED.equals(task.getStatus())) {
            log.info("任务已取消，跳过 taskId={}", taskId);
            return;
        }
        if (asyncTaskMapper.markRunning(taskId, 10) == 0) {
            // 已被其他实例处理或已终态：重复投递直接忽略
            log.info("任务状态不可执行，跳过 taskId={} status={}", taskId, task.getStatus());
            return;
        }

        Map<String, Object> payload = taskService.payloadOf(task);
        Long fileId = toLong(payload.get("fileId"));
        String objectKey = string(payload.get("objectKey"));
        String bucketName = string(payload.get("bucketName"));
        String contentType = string(payload.get("contentType"));
        long imageSize = toLong(payload.get("imageSize")) == null ? 0L : toLong(payload.get("imageSize"));

        // 确认图片真实存在且仍属于任务创建者，避免任务被伪造后读别人的对象
        FileObject file = fileService.getOwned(task.getUserId(), fileId);
        if (!ImageQuestionTaskService.SCENE.equals(file.getScene())) {
            throw new BizException(400, "文件场景不是题目图片");
        }

        try (InputStream in = storageService.download(objectKey)) {
            if (in == null) {
                throw new QuestionVisionClient.VisionException("图片已丢失，请重新上传", false);
            }
        } catch (QuestionVisionClient.VisionException e) {
            throw e;
        } catch (Exception e) {
            throw new QuestionVisionClient.VisionException("读取图片失败：" + e.getMessage(), true, e);
        }

        taskService.markProgress(taskId, 40);
        QuestionVisionClient.Recognition recognition = visionClient.recognize(
                new QuestionVisionClient.Input(fileId, bucketName, objectKey, contentType, imageSize,
                        taskService.extraOf(task)));
        validate(recognition);
        taskService.markSucceeded(taskId, recognition);
        log.info("图片题识别完成 taskId={} subject={} confidence={}",
                taskId, recognition.subject(), recognition.confidence());
    }

    /** 结构校验：字段非空、置信度在 0–1、文本长度可控，避免脏结果写进库。 */
    void validate(QuestionVisionClient.Recognition recognition) {
        if (recognition == null) {
            throw new QuestionVisionClient.VisionException("识别结果为空，请重试", true);
        }
        String questionText = recognition.questionText();
        if (questionText == null || questionText.isBlank()) {
            throw new QuestionVisionClient.VisionException("未能识别出题干，请上传更清晰的照片", false);
        }
        if (questionText.length() > MAX_TEXT) {
            throw new QuestionVisionClient.VisionException("题干过长，无法处理", false);
        }
        if (recognition.confidence() < MIN_CONFIDENCE || recognition.confidence() > MAX_CONFIDENCE) {
            throw new QuestionVisionClient.VisionException("识别结果异常（置信度越界），请重试", true);
        }
        if (recognition.formulas() == null) {
            throw new QuestionVisionClient.VisionException("识别结果缺少公式字段，请重试", true);
        }
        if (recognition.options() == null) {
            throw new QuestionVisionClient.VisionException("识别结果缺少选项字段，请重试", true);
        }
        if (recognition.knowledgePoints() == null) {
            throw new QuestionVisionClient.VisionException("识别结果缺少知识点字段，请重试", true);
        }
        List<QuestionVisionClient.Option> options = recognition.options();
        for (QuestionVisionClient.Option option : options) {
            if (option == null || option.key() == null || option.key().isBlank()) {
                throw new QuestionVisionClient.VisionException("识别结果的选项缺少标号，请重试", true);
            }
        }
    }

    private static String string(Object value) {
        return value == null ? null : String.valueOf(value);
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
}