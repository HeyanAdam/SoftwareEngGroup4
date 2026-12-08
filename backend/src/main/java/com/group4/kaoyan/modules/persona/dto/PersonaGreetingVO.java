package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 数字人问候语。文本按「当前时段 + 人设 + 打卡状态」确定性生成，
 * 不调用大模型，保证接口稳定与可测。
 */
public record PersonaGreetingVO(
        @JsonProperty("greeting") String greeting,
        @JsonProperty("persona_mode") String personaMode,
        @JsonProperty("continuous_days") int continuousDays,
        @JsonProperty("today_checked_in") boolean todayCheckedIn) {
}