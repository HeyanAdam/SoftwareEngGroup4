package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.util.List;

public record MockPaperReport(
        Long paperId,
        String title,
        BigDecimal score,
        BigDecimal totalScore,
        int correctCount,
        int questionCount,
        List<QuestionResult> details,
        List<WeakPoint> weakPoints) {

    public record QuestionResult(
            Long questionId,
            int seq,
            String stem,
            String userAnswer,
            boolean correct,
            String correctAnswer,
            String explanation,
            Long knowledgePointId,
            String knowledgePointName) {
    }

    public record WeakPoint(Long knowledgePointId, String name, int wrongCount) {
    }
}
