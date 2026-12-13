package com.group4.kaoyan.modules.persona.dto;

/**
 * 今日打卡返回。契约 §4.5。
 *
 * <p>与日历条目 {@link CheckinVO} 的区别是多了 checkedIn 与 encouragement，
 * 少一个 note，按契约示例逐字段对齐。</p>
 */
public record CheckinResultVO(
        String checkinDate,
        Boolean checkedIn,
        Integer studyMinutes,
        String mood,
        Integer currentStreakDays,
        String encouragement) {
}