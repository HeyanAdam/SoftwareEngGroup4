package com.group4.kaoyan.modules.persona.dto;

/**
 * 打卡日历条目。契约 §4.6。
 *
 * @param checkinDate       打卡日期，yyyy-MM-dd
 * @param studyMinutes      当日学习分钟数
 * @param mood              GREAT / GOOD / NORMAL / LOW
 * @param note              备注，可能为 null
 * @param currentStreakDays 当天记录的连续天数
 */
public record CheckinVO(
        String checkinDate,
        Integer studyMinutes,
        String mood,
        String note,
        Integer currentStreakDays) {
}