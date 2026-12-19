package com.group4.kaoyan.modules.learning.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 客户端只能提交 UI/交互事实，userId 不在此 DTO 中。
 */
public record LearningEventRequest(
        @NotBlank(message = "事件 ID 不能为空")
        @Size(max = 80, message = "事件 ID 不能超过 80 位")
        String eventId,
        @NotBlank(message = "事件类型不能为空")
        @Size(max = 40, message = "事件类型不能超过 40 位")
        String eventType,
        @NotNull(message = "事件时间不能为空")
        OffsetDateTime occurredAt,
        @Size(max = 32, message = "科目编码不能超过 32 位")
        String subjectCode,
        Long knowledgePointId,
        @Size(max = 32, message = "资源类型不能超过 32 位")
        String resourceType,
        Long resourceId,
        @PositiveOrZero(message = "事件时长不能为负数")
        Long durationMs,
        Map<String, Object> metadata) {
}
