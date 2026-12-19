package com.group4.kaoyan.modules.learning.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record LearningEventBatchRequest(
        @Size(max = 64, message = "会话标识不能超过 64 位")
        String sessionId,
        @NotEmpty(message = "事件列表不能为空")
        @Size(max = 100, message = "单次最多上报 100 条事件")
        List<@Valid LearningEventRequest> events) {
}
