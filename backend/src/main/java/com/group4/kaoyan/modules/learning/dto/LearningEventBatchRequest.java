package com.group4.kaoyan.modules.learning.dto;

import java.util.List;

public record LearningEventBatchRequest(String sessionId, List<LearningEventRequest> events) {
}
