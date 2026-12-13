package com.group4.kaoyan.modules.persona.dto;

/**
 * 打卡统计，overview 聚合时在模块内传递，不单独对外暴露接口。
 *
 * @param todayCheckedIn    今天是否已打卡
 * @param currentStreakDays 当前连续天数：今天未打卡但昨天有记录时从昨天起算
 * @param weekCheckinCount  本周一至今天的打卡数
 */
public record CheckinStatsVO(
        Boolean todayCheckedIn,
        Integer currentStreakDays,
        Integer weekCheckinCount) {
}