package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;

/** 交卷结果，status 对外恒为 SCORED。 */
public record SubmitPaperResult(
        Long paperId,
        String status,
        BigDecimal score,
        BigDecimal totalScore,
        Integer correctCount,
        Integer questionCount) {
}