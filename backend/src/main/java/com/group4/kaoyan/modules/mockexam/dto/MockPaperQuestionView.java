package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.util.Map;

/**
 * 模拟卷题目。未交卷时 userAnswer / correct / correctAnswer / explanation 均为 null，
 * 防止前端或抓包提前看到答案。
 */
public record MockPaperQuestionView(
        int seq,
        Long questionId,
        String type,
        String difficulty,
        String stem,
        Map<String, String> options,
        BigDecimal score,
        String userAnswer,
        Boolean correct,
        String correctAnswer,
        String explanation,
        Long knowledgePointId,
        String knowledgePointName) {
}
