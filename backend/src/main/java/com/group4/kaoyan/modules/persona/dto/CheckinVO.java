// [精读] 所属任务：AI 数字人（DTO：GET /persona/checkins 日历条目）。checkinDate 固定 yyyy-MM-dd 字符串，mood 大写，note 可为 null，currentStreakDays 是当时写入这一行时算出的连签快照，不是实时值。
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