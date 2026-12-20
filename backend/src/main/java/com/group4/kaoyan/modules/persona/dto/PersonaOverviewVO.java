// [精读] 所属任务：AI 数字人（DTO：GET /persona/overview 返回，前端唯一总数据）。
// [精读] 字段来源：settings←PersonaSettingsService.getSettings；greeting←PersonaGreetingService；todayCheckedIn/currentStreakDays/weekCheckinCount←CheckinStatsVO；todayTaskCount/completedTaskCount/estimatedStudyMinutes←StudyPlanService.today().summary；overdueTaskCount 由 PersonaOverviewService 对 tasks 流过滤 overdue 统计。
// [精读] 易混：与前端 types.ts 的 PersonaOverview 一一对应；settings 是嵌套的 PersonaSettingsVO，四个字段与前端 PersonaSettings 完全一致。
package com.group4.kaoyan.modules.persona.dto;

/**
 * 数字人总览。契约 §4.4，供完整伴学页和悬浮数字人一次加载全部状态。
 *
 * <p>任务数据来自 {@code StudyPlanService.today(userId)}，不接受前端传值。</p>
 */
public record PersonaOverviewVO(
        PersonaSettingsVO settings,
        String greeting,
        Boolean todayCheckedIn,
        Integer currentStreakDays,
        Integer weekCheckinCount,
        Integer todayTaskCount,
        Integer completedTaskCount,
        Integer overdueTaskCount,
        Integer estimatedStudyMinutes) {
}