package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 试卷详情（GET /api/v1/mock-papers/{paperId}）。
 *
 * <p>未交卷时 answer / explanation / knowledgePoints / report 一律为 null，
 * 避免答题页提前拿到答案；列表与详情都只返回当前用户的试卷。</p>
 */
public record PaperDetailVO(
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
        List<PaperQuestionVO> questions,
        MockReportVO report) {

    public PaperDetailVO {
        questions = questions == null ? List.of() : List.copyOf(questions);
    }

    public record PaperQuestionVO(
            Integer seq,
            Long questionId,
            String type,
            String stem,
            Map<String, String> options,
            BigDecimal score,
            String userAnswer,
            Integer correct,
            String answer,
            String explanation,
            List<KpBrief> knowledgePoints) {
    }

    public record KpBrief(Long knowledgePointId, String name) {
    }
}