package com.group4.kaoyan.modules.mockexam.dto;

import java.util.List;

/**
 * 交卷请求（POST /api/v1/mock-papers/{paperId}/submit）。
 *
 * <p>answers 允许缺项，缺项按未作答判错；出现不属于本卷的 questionId 直接拒绝。</p>
 */
public record SubmitPaperRequest(List<AnswerItem> answers) {

    public record AnswerItem(Long questionId, String answer) {
    }
}