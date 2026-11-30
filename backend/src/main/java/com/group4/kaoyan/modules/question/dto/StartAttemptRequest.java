package com.group4.kaoyan.modules.question.dto;

/**
 * 开始练习请求。推荐与任务可选，但一旦传入必须属于当前用户。
 */
public record StartAttemptRequest(Long questionId, Long recommendationId, Long taskId) {
}
