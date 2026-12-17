package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.group4.kaoyan.modules.noticecalendar.dto.StudentExamYear;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanCalendar;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanCalendarMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.StudentUserMapper;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationCommand;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationResult;
import com.group4.kaoyan.modules.notification.service.NotificationCreationService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 考试节点提醒（10.3 要求的四个点）：
 * 重复扫描不重复推送、落库失败不推送、时区边界按北京时间算、当天节点也要提醒。
 */
class CalendarReminderServiceTest {

    /** 北京时间 2026-12-16 10:00；若误用 UTC 会算成 12-16 02:00，日期仍是 16，所以另配时区边界用例 */
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-16T02:00:00Z"), ZoneId.of("Asia/Shanghai"));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    private KaoyanCalendarMapper calendarMapper;
    private StudentUserMapper studentUserMapper;
    private NotificationCreationService creationService;
    private CalendarReminderService service;

    @BeforeEach
    void setUp() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, KaoyanCalendar.class);

        calendarMapper = mock(KaoyanCalendarMapper.class);
        studentUserMapper = mock(StudentUserMapper.class);
        creationService = mock(NotificationCreationService.class);
        service = new CalendarReminderService(calendarMapper, studentUserMapper, creationService, CLOCK);

        when(studentUserMapper.selectStudentExamYears())
                .thenReturn(List.of(student(10L, 2027), student(11L, 2027)));
        when(creationService.createAndPush(any()))
                .thenReturn(new CreateNotificationResult(true, null, 1L));
    }

    private StudentExamYear student(Long userId, Integer examYear) {
        StudentExamYear student = new StudentExamYear();
        student.setUserId(userId);
        student.setExamYear(examYear);
        return student;
    }

    @Test
    @DisplayName("只对 7/3/1/0 天生成提醒，10 天后的节点跳过")
    void onlyAdvanceDaysGenerate() {
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(11L, "预报名", TODAY.plusDays(3)),
                node(12L, "初试", TODAY.plusDays(10))));

        int created = service.execute();

        assertEquals(2, created, "只有 3 天后的节点命中，2 个学生各一条");
        ArgumentCaptor<CreateNotificationCommand> captor =
                ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(creationService, times(2)).createAndPush(captor.capture());
        assertTrue(captor.getAllValues().stream().allMatch(c -> "EXAM_MILESTONE".equals(c.type())));
        assertTrue(captor.getAllValues().stream()
                .allMatch(c -> c.dedupKey().contains(":3")), "幂等键里要带提前天数");
    }

    @Test
    @DisplayName("重复扫描：幂等键命中时第二次不再计数")
    void repeatedScanIsIdempotent() {
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(11L, "预报名", TODAY.plusDays(1))));
        when(creationService.createAndPush(any()))
                .thenReturn(new CreateNotificationResult(true, null, 1L))
                .thenReturn(new CreateNotificationResult(false, null, 1L))
                .thenReturn(new CreateNotificationResult(false, null, 1L))
                .thenReturn(new CreateNotificationResult(false, null, 1L));

        assertEquals(1, service.execute(), "第一轮两个学生只算一条新建");
        assertEquals(0, service.execute(), "第二轮同节点同天数已被幂等键拦下");
    }

    @Test
    @DisplayName("年份对不上不推：2027 的节点不发给备考 2028 的学生")
    void skipsOtherExamYear() {
        when(studentUserMapper.selectStudentExamYears())
                .thenReturn(List.of(student(10L, 2028), student(11L, null)));
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(11L, "预报名", TODAY.plusDays(3))));

        assertEquals(0, service.execute());
        verify(creationService, org.mockito.Mockito.never()).createAndPush(any());
    }

    @Test
    @DisplayName("落库失败只影响本人，不影响其他学生")
    void singleUserFailureDoesNotBlockOthers() {
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(11L, "预报名", TODAY.plusDays(0))));
        when(creationService.createAndPush(any()))
                .thenThrow(new IllegalStateException("db down"))
                .thenReturn(new CreateNotificationResult(true, null, 1L));

        assertEquals(1, service.execute(), "一个学生失败，另一个照常生成");
    }

    @Test
    @DisplayName("当天节点用 URGENT 且文案是「今天是」，不是「还有 0 天」")
    void todayNodeUsesUrgentWording() {
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(11L, "网上确认", TODAY)));

        service.execute();

        ArgumentCaptor<CreateNotificationCommand> captor =
                ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(creationService, times(2)).createAndPush(captor.capture());
        CreateNotificationCommand first = captor.getAllValues().get(0);
        assertEquals("URGENT", first.severity());
        assertTrue(first.content().startsWith("今天是「"), "当天不能说成还有 0 天");
        assertEquals("/notices?tab=calendar", first.actionPath(), "点了要落到日历页");
    }

    @Test
    @DisplayName("时区边界：北京时间已跨日时按北京日期算天数")
    void timezoneBoundaryUsesShanghaiDate() {
        // UTC 2026-12-16T17:00Z = 北京 2026-12-17 01:00，节点 12-20 应是「还有 3 天」
        Clock lateNight = Clock.fixed(Instant.parse("2026-12-16T17:00:00Z"),
                ZoneId.of("Asia/Shanghai"));
        CalendarReminderService lateService =
                new CalendarReminderService(calendarMapper, studentUserMapper, creationService, lateNight);
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                node(12L, "初试", LocalDate.of(2026, 12, 20))));

        assertEquals(2, lateService.execute(), "按北京日期 12-17 算，距 12-20 正好 3 天，命中提前 3 天");
    }

    private KaoyanCalendar node(Long id, String title, LocalDate startDate) {
        KaoyanCalendar node = new KaoyanCalendar();
        node.setId(id);
        node.setYear(2027);
        node.setStage("报名");
        node.setTitle(title);
        node.setStartDate(startDate);
        node.setPublishStatus("PUBLISHED");
        return node;
    }
}
