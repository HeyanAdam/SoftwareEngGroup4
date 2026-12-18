package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;

/** 试卷列表项（GET /api/v1/mock-papers）。 */
public record PaperListItemVO(
        Long paperId,
        String title,
        String subject,
        Integer questionCount,
        BigDecimal totalScore,
        String status,
        BigDecimal score,
        Integer correctCount,
        String startedAt,
        String submittedAt,
        String createTime) {
}