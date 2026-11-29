package com.group4.kaoyan.modules.question.dto;

import java.util.List;
import java.util.Map;

/**
 * 练习取题 VO。绝不包含 answer / explanation。
 */
public record QuestionPracticeVO(
        Long id,
        String questionCode,
        String type,
        String difficulty,
        String stem,
        Map<String, String> options,
        List<KnowledgePointBrief> knowledgePoints) {

    public record KnowledgePointBrief(Long id, String name) {
    }
}
