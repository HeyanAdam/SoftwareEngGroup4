package com.group4.kaoyan.modules.notification.job;

import com.group4.kaoyan.modules.notification.service.ReminderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 考研日历节点提醒（大纲、预报名、确认、准考证、初试、成绩、国家线…）。
 *
 * <p>与考试日期、任务截止提醒同一套结构：Job 只负责按点触发，
 * 扫描与生成全部交给 {@link ReminderService#executeCalendarNodeReminders()}。</p>
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class CalendarNodeReminderJob {

    private final ReminderService reminderService;

    @Scheduled(cron = "${kaoyan.notification.calendar-node-cron:0 30 9 * * *}",
            zone = "Asia/Shanghai")
    public void run() {
        try {
            int created = reminderService.executeCalendarNodeReminders();
            if (created > 0) {
                log.info("已生成日历节点提醒 {} 条", created);
            }
        } catch (Exception e) {
            log.error("日历节点提醒任务失败", e);
        }
    }
}
