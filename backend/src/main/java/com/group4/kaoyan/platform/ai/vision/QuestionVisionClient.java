package com.group4.kaoyan.platform.ai.vision;

import java.util.List;

/**
 * 题目图片识别端口（视觉模型）。
 *
 * <p>无模型电脑用 {@link MockQuestionVisionClient}；模型电脑只需实现
 * {@link LocalQuestionVisionClient}，业务链路（上传、任务、附件、会话）不用改。</p>
 */
public interface QuestionVisionClient {

    /** 识别输入：图片在对象存储中的位置 + 用户补充描述，不传任何登录态。 */
    record Input(
            Long fileId,
            String bucketName,
            String objectKey,
            String contentType,
            long imageSize,
            String extraQuestion) {
    }

    record Option(String key, String text) {
    }

    /**
     * 识别结果。字段与冻结契约一致，消费者写回 {@code sys_async_task.result_json} 前会做结构校验。
     */
    record Recognition(
            String subject,
            String questionText,
            List<String> formulas,
            List<Option> options,
            List<String> knowledgePoints,
            double confidence) {
    }

    /**
     * 识别失败。{@code retryable} 决定任务能否重试：
     * 超时、网络类失败可重试；图片无法识别不可重试。
     */
    class VisionException extends RuntimeException {

        private final boolean retryable;

        public VisionException(String message, boolean retryable) {
            super(message);
            this.retryable = retryable;
        }

        public VisionException(String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.retryable = retryable;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }

    Recognition recognize(Input input);
}