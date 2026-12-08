package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 打卡结果。前端据此刷新连续天数与今日时长，不必再拉一次概览。
 */
public record PersonaCheckinResultVO(
        @JsonProperty("checkin_date") String checkinDate,
        @JsonProperty("continuous_days") int continuousDays,
        @JsonProperty("total_checkin_days") int totalCheckinDays,
        @JsonProperty("today_study_duration") int todayStudyDuration) {
}