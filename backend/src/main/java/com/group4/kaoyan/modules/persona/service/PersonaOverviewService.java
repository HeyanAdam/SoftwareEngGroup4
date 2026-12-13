package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.modules.persona.dto.PersonaGreetingVO;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.dto.CheckinStatsVO;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.StudyTaskVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 数字人总览 Service。契约 §4.4、§8.4。
 *
 * <p>任务数据统一走 {@link StudyPlanService#today(Long)}，不直接读 StudyTaskMapper，
 * 保持模块间只通过 Service 交互。</p>
 */
@Service
@RequiredArgsConstructor
public class PersonaOverviewService {

    private final PersonaSettingsService personaSettingsService;
    private final PersonaCheckinService personaCheckinService;
    private final PersonaGreetingService personaGreetingService;
    private final StudyPlanService studyPlanService;
    private final Clock studyClock;

    public PersonaOverviewVO overview(Long userId) {
        PersonaSettingsVO settings = personaSettingsService.getSettings(userId);

        StudyPlanVO plan = studyPlanService.today(userId);
        TodayStudySummary summary = plan == null || plan.summary() == null
                ? TodayStudySummary.empty() : plan.summary();
        List<StudyTaskVO> tasks = plan == null || plan.tasks() == null ? List.of() : plan.tasks();

        int overdueCount = (int) tasks.stream().filter(StudyTaskVO::overdue).count();
        int estimatedMinutes = tasks.stream()
                .filter(task -> !"CANCELLED".equals(task.status()))
                .mapToInt(task -> task.estimatedMinutes() == null ? 0 : task.estimatedMinutes())
                .sum();

        LocalDate today = LocalDate.now(studyClock);
        CheckinStatsVO stats = personaCheckinService.stats(userId, today);
        PersonaGreetingVO greeting = personaGreetingService.greeting(
                settings.mode(), summary.totalTasks(), summary.completedTasks(),
                overdueCount, Boolean.TRUE.equals(stats.todayCheckedIn()), LocalTime.now(studyClock));

        return new PersonaOverviewVO(
                settings,
                greeting.greeting(),
                stats.todayCheckedIn(),
                stats.currentStreakDays(),
                stats.weekCheckinCount(),
                summary.totalTasks(),
                summary.completedTasks(),
                overdueCount,
                estimatedMinutes);
    }
}