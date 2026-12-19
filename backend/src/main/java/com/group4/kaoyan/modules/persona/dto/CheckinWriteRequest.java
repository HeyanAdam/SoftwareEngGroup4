// [精读] 所属任务：AI 数字人（DTO：今日打卡入参）。Bean Validation 只挡明显越界（studyMinutes 0~1440、mood ≤24 位、note ≤200 字），枚举合法性与 trim/空串归一在 PersonaCheckinService 里做。
// [精读] 易混：三个字段都可空——studyMinutes 缺省取今日计划预计时长（不是 0），mood 缺省 NORMAL，note 空串会被存成 null。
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
