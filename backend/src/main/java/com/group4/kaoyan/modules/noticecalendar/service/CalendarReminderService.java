package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.modules.noticecalendar.dto.StudentExamYear;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanCalendar;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanCalendarMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.StudentUserMapper;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationCommand;
import com.group4.kaoyan.modules.notification.service.NotificationCreationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * 考试节点提醒：复用统一的通知创建链路（{@link NotificationCreationService}）。
 *
 * <p>通知类型固定 {@code EXAM_MILESTONE}，幂等键包含
 * {@code user_id + EXAM_MILESTONE + 节点日期 + 提前天数}，同一节点同一天只提醒一次；
 * 重复扫描、重复调度都不会多出铃铛。</p>
 *
 * <p>提前天数取 7 / 3 / 1 / 0（当天），与 {@code ReminderService} 的考试日期提醒同一套节奏。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CalendarReminderService {

    private static final Set<Integer> ADVANCE_DAYS = Set.of(7, 3, 1, 0);

    private final KaoyanCalendarMapper calendarMapper;
    private final StudentUserMapper studentUserMapper;
    private final NotificationCreationService notificationCreationService;
    private final Clock studyClock;

    public int execute() {
        LocalDate today = LocalDate.now(studyClock);
        List<KaoyanCalendar> nodes = calendarMapper.selectList(Wrappers.<KaoyanCalendar>lambdaQuery()
                .eq(KaoyanCalendar::getPublishStatus, "PUBLISHED")
                .isNotNull(KaoyanCalendar::getStartDate));
        if (nodes.isEmpty()) {
            return 0;
        }
        List<StudentExamYear> students = studentUserMapper.selectStudentExamYears();
        if (students.isEmpty()) {
            return 0;
        }
        int created = 0;
        for (KaoyanCalendar node : nodes) {
            // 手册 10.1：按用户考试日期生成提醒——节点年份与学生备考年份对不上就不推
            if (node.getYear() == null) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(today, node.getStartDate());
            if (!ADVANCE_DAYS.contains((int) days)) {
                continue;
            }
            for (StudentExamYear student : students) {
                if (!node.getYear().equals(student.getExamYear())) {
                    continue;
                }
                Long userId = student.getUserId();
                try {
                    CreateNotificationCommand command = new CreateNotificationCommand(
                            userId,
                            "EXAM_MILESTONE",
                            days <= 1 ? "URGENT" : "WARNING",
                            "考试节点提醒：" + node.getStage(),
                            (days == 0 ? "今天是「" : "距离「") + node.getTitle() + "」"
                                    + (days == 0 ? "」" : "还有 " + days + " 天"),
                            "/notices?tab=calendar",
                            "EXAM_MILESTONE:CALENDAR:%d:%d:%s:%d".formatted(
                                    userId, node.getId(), node.getStartDate(), days));
                    if (notificationCreationService.createAndPush(command).created()) {
                        created++;
                    }
                } catch (Exception e) {
                    log.warn("日历节点提醒生成失败 nodeId={} userId={}：{}",
                            node.getId(), userId, e.getMessage());
                }
            }
        }
        return created;
    }
}
