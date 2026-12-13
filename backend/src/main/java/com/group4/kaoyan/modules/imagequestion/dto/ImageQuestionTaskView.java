package com.group4.kaoyan.modules.imagequestion.dto;

import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;

/**
 * 识别任务对外视图（GET /api/v1/image-question-tasks/{taskId}）。
 *
 * <p>状态对外只暴露 QUEUED / PROCESSING / SUCCEEDED / FAILED / CANCELLED，
 * 内部 PENDING / RETRY_WAIT 统一折叠成 QUEUED，避免前端跟着内部实现改。</p>
 */
public record ImageQuestionTaskView(
        Long taskId,
        String status,
        Integer progress,
        Integer retryCount,
        String errorMessage,
        boolean retryable,
        Long fileId,
        String extraQuestion,
        QuestionVisionClient.Recognition recognition) {
}