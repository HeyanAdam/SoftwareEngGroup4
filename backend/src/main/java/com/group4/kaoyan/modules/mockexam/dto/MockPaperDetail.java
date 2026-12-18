package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

public record MockPaperDetail(
        Long paperId,
        String title,
        String subject,
        String status,
        int questionCount,
        BigDecimal totalScore,
        BigDecimal score,
        OffsetDateTime submittedAt,
        List<MockPaperQuestionView> questions) {
}
