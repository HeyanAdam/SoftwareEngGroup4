package com.group4.kaoyan.modules.persona.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * 今日打卡入参。契约 §4.5。
 *
 * <p>studyMinutes 为空时由服务端取今日已完成任务的预计分钟数；
 * mood 为空按 NORMAL 处理；note 最长 200 字。</p>
 */
public record CheckinWriteRequest(
        @Min(value = 0, message = "学习时长不能为负数")
        @Max(value = 1440, message = "学习时长不能超过 1440 分钟")
        Integer studyMinutes,
        @Size(max = 24, message = "心情标识不能超过 24 位")
        String mood,
        @Size(max = 200, message = "打卡备注不能超过 200 字")
        String note) {
}
