package com.group4.kaoyan.modules.mockexam.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 交卷请求（POST /api/v1/mock-papers/{paperId}/submit）。
 *
 * <p>answers 允许缺项，缺项按未作答判错；出现不属于本卷的 questionId 直接拒绝。</p>
 */
public record SubmitPaperRequest(
        @NotNull(message = "答案列表不能为空")
        @Size(max = 200, message = "单卷答案不能超过 200 条")
        List<@Valid AnswerItem> answers) {

    public record AnswerItem(
            @NotNull(message = "题目 ID 不能为空")
            Long questionId,
            @Size(max = 20000, message = "单题答案不能超过 20000 字")
            String answer) {
    }
}
