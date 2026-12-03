package com.group4.kaoyan.modules.learning.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RealtimeProfileView(
        Long userId,
        String subjectCode,
        Long knowledgePointId,
        BigDecimal masteryScore,
        BigDecimal confusionScore,
        Integer questionCount5m,
        Integer wrongCount30m,
        BigDecimal correctRate7d,
        BigDecimal recommendationClickRate,
        LocalDateTime lastActiveAt,
        Integer profileVersion,
        Long lastMessageId) {
}
