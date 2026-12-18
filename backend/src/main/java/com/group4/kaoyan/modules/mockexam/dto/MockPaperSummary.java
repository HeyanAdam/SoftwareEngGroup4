package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

public record MockPaperSummary(
        Long paperId,
        String title,
        String subject,
        String status,
        int questionCount,
        BigDecimal score,
        BigDecimal totalScore,
        OffsetDateTime submittedAt) {
}
