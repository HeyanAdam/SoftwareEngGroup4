package com.group4.kaoyan.modules.interview.dto;

/**
 * 题目对外视图（契约冻结）。
 *
 * <p><b>红线</b>：绝不携带 {@code referencePoints}（评分参考要点），
 * 该字段只存在于实体与分析 Prompt 中。</p>
 */
public record InterviewQuestionView(
        Long id,
        String subject,
        String category,
        String content,
        String difficulty,
        Integer prepareSeconds,
        Integer answerSeconds) {
}
