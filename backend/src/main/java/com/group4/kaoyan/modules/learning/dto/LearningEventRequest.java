package com.group4.kaoyan.modules.learning.dto;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 客户端只能提交 UI/交互事实，userId 不在此 DTO 中。
 */
public record LearningEventRequest(
        String eventId,
        String eventType,
        OffsetDateTime occurredAt,
        String subjectCode,
        Long knowledgePointId,
        String resourceType,
        Long resourceId,
        Long durationMs,
        Map<String, Object> metadata) {
}
