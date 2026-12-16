package com.group4.kaoyan.modules.noticecalendar.job;

import com.group4.kaoyan.modules.noticecalendar.service.CalendarReminderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 每天 09:30 扫一次考研日历节点（7/3/1/0 天），与考试日期提醒同一套通知链路。 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class CalendarReminderJob {

    private final CalendarReminderService calendarReminderService;

    @Scheduled(cron = "${kaoyan.notification.calendar-reminder-cron:0 30 9 * * *}",
            zone = "Asia/Shanghai")
    public void run() {
        try {
            int created = calendarReminderService.execute();
            if (created > 0) {
                log.info("已生成日历节点提醒 {} 条", created);
            }
        } catch (Exception e) {
            log.error("日历节点提醒任务失败", e);
        }
    }
}
