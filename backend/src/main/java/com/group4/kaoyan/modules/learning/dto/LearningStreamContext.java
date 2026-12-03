package com.group4.kaoyan.modules.learning.dto;

import java.util.Map;

/**
 * Kafka 事件中的 UI/交互字段。业务事件使用空上下文即可。
 */
public record LearningStreamContext(
        String clientEventId,
        String sessionId,
        String subjectCode,
        String resourceType,
        Long resourceId,
        Long durationMs,
        Map<String, Object> metadata) {

    public LearningStreamContext {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }

    public static LearningStreamContext empty() {
        return new LearningStreamContext(null, null, null, null, null, null, Map.of());
    }
}
