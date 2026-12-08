package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 伴学概览：数字人首页一次拿全，包含配置回显与打卡统计，避免前端串行发三个请求。
 */
public record PersonaOverviewVO(
        @JsonProperty("persona_mode") String personaMode,
        @JsonProperty("avatar_key") String avatarKey,
        @JsonProperty("voice_enabled") boolean voiceEnabled,
        @JsonProperty("continuous_days") int continuousDays,
        @JsonProperty("total_checkin_days") int totalCheckinDays,
        @JsonProperty("month_checkin_days") int monthCheckinDays,
        @JsonProperty("today_checked_in") boolean todayCheckedIn,
        @JsonProperty("today_study_duration") int todayStudyDuration) {
}