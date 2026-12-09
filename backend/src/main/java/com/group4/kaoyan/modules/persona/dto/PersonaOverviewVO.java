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