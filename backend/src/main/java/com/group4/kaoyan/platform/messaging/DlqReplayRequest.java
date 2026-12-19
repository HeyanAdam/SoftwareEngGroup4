package com.group4.kaoyan.platform.messaging;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record DlqReplayRequest(
        @Min(value = 1, message = "重放数量至少为 1")
        @Max(value = DeadLetterReplayService.MAX_LIMIT, message = "单次重放不能超过 500 条")
        Integer limit) {
}
