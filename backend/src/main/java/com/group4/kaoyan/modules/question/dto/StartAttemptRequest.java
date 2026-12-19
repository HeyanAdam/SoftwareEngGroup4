package com.group4.kaoyan.modules.question.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 开始练习请求。推荐与任务可选，但一旦传入必须属于当前用户。
 */
public record StartAttemptRequest(
        @NotNull(message = "题目 ID 不能为空")
        Long questionId,
        Long recommendationId,
        Long taskId) {
}
