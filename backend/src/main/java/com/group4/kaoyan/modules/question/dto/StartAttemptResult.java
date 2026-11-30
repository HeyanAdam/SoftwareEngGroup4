package com.group4.kaoyan.modules.question.dto;

import java.time.OffsetDateTime;

/**
 * 开始练习返回。同一 (userId, recommendationId) 重复开始返回原 attemptId。
 */
public record StartAttemptResult(
        Long attemptId,
        Long questionId,
        String status,
        OffsetDateTime startedAt) {
}
