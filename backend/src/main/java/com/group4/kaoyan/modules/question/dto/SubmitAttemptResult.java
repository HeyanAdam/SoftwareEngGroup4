package com.group4.kaoyan.modules.question.dto;

/**
 * 提交答案返回。knowledgePointState 在题目无关联知识点时为 null。
 */
public record SubmitAttemptResult(
        Long attemptId,
        boolean correct,
        String correctAnswer,
        String explanation,
        KnowledgePointStateVO knowledgePointState) {
}
