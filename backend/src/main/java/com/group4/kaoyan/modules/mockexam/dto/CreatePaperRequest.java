package com.group4.kaoyan.modules.mockexam.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 组卷请求（POST /api/v1/mock-papers）。
 *
 * <p>subject 必须沿用 question.subject 的真实取值；knowledgePointId 只作优先抽题依据，
 * 数量不足时必须回落到同学科补齐。</p>
 */
public record CreatePaperRequest(
        @NotBlank(message = "科目不能为空")
        @Size(max = 32, message = "科目不能超过 32 位")
        String subject,
        Long knowledgePointId,
        @NotNull(message = "题目数量不能为空")
        @Min(value = 1, message = "题目数量至少为 1")
        @Max(value = 100, message = "题目数量不能超过 100")
        Integer questionCount) {
}
