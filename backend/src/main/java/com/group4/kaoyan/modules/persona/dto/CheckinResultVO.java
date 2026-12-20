// [精读] 所属任务：AI 数字人（DTO：PUT /persona/checkins/today 的返回）。字段与前端 CheckinResult 一一对应，前端 adaptCheckinResult 兜底。
// [精读] 易混：比日历条目 CheckinVO 多 checkedIn、encouragement，少 note；encouragement 由后端按连续天数分档生成，前端只负责展示。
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