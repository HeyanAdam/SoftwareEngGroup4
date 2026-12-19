package com.group4.kaoyan.modules.question.dto;

/**
 * 题库练习进度。
 *
 * <p>进度由已提交的答题记录实时计算，不另存一份可失真的计数。</p>
 */
public record PracticeBankView(
        String subject,
        String label,
        int total,
        int answered,
        Long nextQuestionId,
        boolean completed) {
}
