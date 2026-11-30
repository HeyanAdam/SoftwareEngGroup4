package com.group4.kaoyan.modules.learning.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 写入学习事件的命令。事件消费者不读取登录态，userId 必须显式携带。
 */
public record LearningEventCommand(
        Long userId,
        String eventType,
        String sourceType,
        Long sourceId,
        Long messageId,
        Long knowledgePointId,
        String intent,
        BigDecimal confidence,
        BigDecimal value,
        String idempotencyKey,
        LocalDateTime occurredAt) {
}
