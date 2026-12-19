package com.group4.kaoyan.modules.question.dto;

import jakarta.validation.constraints.Size;

/**
 * 提交答案请求。
 */
public record SubmitAttemptRequest(
        @Size(max = 20000, message = "答案不能超过 20000 字")
        String answer) {
}
