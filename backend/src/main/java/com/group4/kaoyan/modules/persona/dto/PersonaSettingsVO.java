// [精读] 所属任务：AI 数字人（DTO：数字人设置返回）。默认值来自 PersonaSettingsService.defaultSettings()：GENTLE / voiceEnabled=true / autoRead=true / speechRate=0.95，从未配置过也返回默认值（不落库、不 404）。
// [精读] 易混：库里 0/1 的整型在这里已转成 Boolean；字段只有 mode、voiceEnabled、autoRead、speechRate 四个，前端 types.ts 的 PersonaSettings 与之一一对应。
package com.group4.kaoyan.modules.persona.dto;

import java.math.BigDecimal;

/**
 * 数字人设置返回。契约 §4.2，字段名必须是 camelCase，布尔值不能返回 0/1。
 *
 * <p>用户从未配置过时返回默认值，不落库、不返回 404。</p>
 */
public record PersonaSettingsVO(
        String mode,
        Boolean voiceEnabled,
        Boolean autoRead,
        BigDecimal speechRate) {
}