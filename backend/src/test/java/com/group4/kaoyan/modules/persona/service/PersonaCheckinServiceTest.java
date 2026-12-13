package com.group4.kaoyan.modules.persona.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.modules.persona.dto.CheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.CheckinStatsVO;
import com.group4.kaoyan.modules.persona.dto.CheckinVO;
import com.group4.kaoyan.modules.persona.dto.CheckinWriteRequest;
import com.group4.kaoyan.modules.persona.entity.StudyCheckin;
import com.group4.kaoyan.modules.persona.mapper.StudyCheckinMapper;
import com.group4.kaoyan.modules.studyplan.dto.StudyPlanVO;
import com.group4.kaoyan.modules.studyplan.dto.TodayStudySummary;
import com.group4.kaoyan.modules.studyplan.service.StudyPlanService;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 打卡契约测试：upsert、连续天数、日历边界、字段校验。
 */
@DisplayName("打卡 Service")
class PersonaCheckinServiceTest {

    private static final long USER_ID = 2L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    private StudyCheckinMapper mapper;
    private StudyPlanService studyPlanService;
    private PersonaCheckinService service;

    @BeforeEach
    void setUp() {
        mapper = mock(StudyCheckinMapper.class);
        studyPlanService = mock(StudyPlanService.class);
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T02:00:00Z"), ZoneId.of("Asia/Shanghai"));
        service = new PersonaCheckinService(mapper, studyPlanService, clock);
    }

    @Test
    @DisplayName("今日第一次打卡：新增一行，连续天数为 1")
    void firstCheckinInsertsRow() {
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any())).thenReturn(List.of());
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);

        CheckinResultVO result = service.checkinToday(USER_ID,
                new CheckinWriteRequest(75, "GOOD", "完成了线代和英语阅读"));

        ArgumentCaptor<StudyCheckin> captor = ArgumentCaptor.forClass(StudyCheckin.class);
        verify(mapper).insert(captor.capture());
        assertEquals(1, captor.getValue().getCurrentStreakDays());
        assertEquals("2026-12-09", result.checkinDate());
        assertEquals(Boolean.TRUE, result.checkedIn());
        assertEquals(75, result.studyMinutes());
        assertEquals("GOOD", result.mood());
        assertEquals(1, result.currentStreakDays());
    }

    @Test
    @DisplayName("同一天第二次打卡：更新原行，不产生第二行")
    void secondCheckinUpdatesSameRow() {
        StudyCheckin existing = new StudyCheckin();
        existing.setId(31L);
        existing.setUserId(USER_ID);
        existing.setCheckinDate(TODAY);
        existing.setCurrentStreakDays(1);
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any())).thenReturn(List.of(TODAY));
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(existing);

        CheckinResultVO result = service.checkinToday(USER_ID,
                new CheckinWriteRequest(120, "GREAT", null));

        verify(mapper).updateById(existing);
        verify(mapper, never()).insert(any());
        assertEquals(120, result.studyMinutes());
        assertEquals(1, result.currentStreakDays());
    }

    @Test
    @DisplayName("连续三天打卡返回 3")
    void streakCountsThreeDays() {
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(TODAY, TODAY.minusDays(1), TODAY.minusDays(2)));
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);

        CheckinResultVO result = service.checkinToday(USER_ID, new CheckinWriteRequest(60, null, null));

        assertEquals(3, result.currentStreakDays());
    }

    @Test
    @DisplayName("今天未打卡但昨天有记录：连续天数不清零")
    void streakNotResetWhenTodayMissing() {
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(TODAY.minusDays(1), TODAY.minusDays(2)));

        assertEquals(2, service.currentStreak(USER_ID, TODAY));
    }

    @Test
    @DisplayName("中间断了一天：连续天数从 1 重新开始")
    void streakResetsAfterGap() {
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(TODAY.minusDays(2)));
        assertEquals(0, service.currentStreak(USER_ID, TODAY));

        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);
        CheckinResultVO result = service.checkinToday(USER_ID, new CheckinWriteRequest(30, null, null));
        assertEquals(1, result.currentStreakDays());
    }

    @Test
    @DisplayName("studyMinutes 为空时取今日已完成任务的预计分钟数")
    void blankMinutesFallsBackToPlanSummary() {
        StudyPlanVO plan = new StudyPlanVO(1L, TODAY, "计划", null, null,
                new TodayStudySummary(1, 3, 45, 0), List.of());
        when(studyPlanService.today(USER_ID)).thenReturn(plan);
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any())).thenReturn(List.of());
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);

        CheckinResultVO result = service.checkinToday(USER_ID, new CheckinWriteRequest(null, null, null));

        assertEquals(45, result.studyMinutes());
    }

    @Test
    @DisplayName("学习分钟数超出 0～1440 返回 400")
    void rejectsMinutesOutOfRange() {
        BizException e = assertThrows(BizException.class, () -> service.checkinToday(USER_ID,
                new CheckinWriteRequest(2000, null, null)));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("非法心情返回 400")
    void rejectsUnknownMood() {
        BizException e = assertThrows(BizException.class, () -> service.checkinToday(USER_ID,
                new CheckinWriteRequest(60, "HAPPY", null)));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("备注超过 200 字返回 400")
    void rejectsLongNote() {
        String note = "学".repeat(201);
        BizException e = assertThrows(BizException.class, () -> service.checkinToday(USER_ID,
                new CheckinWriteRequest(60, "GOOD", note)));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("默认查询最近 30 天")
    void calendarDefaultsTo30Days() {
        when(mapper.selectBetween(USER_ID, TODAY.minusDays(29), TODAY)).thenReturn(List.of());

        List<CheckinVO> list = service.calendar(USER_ID, null, null);

        assertTrue(list.isEmpty());
        verify(mapper).selectBetween(USER_ID, TODAY.minusDays(29), TODAY);
    }

    @Test
    @DisplayName("查询范围超过 92 天返回 400")
    void calendarRejectsTooWideRange() {
        LocalDate from = TODAY.minusDays(92);
        BizException e = assertThrows(BizException.class, () -> service.calendar(USER_ID, from, TODAY));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("from 晚于 to 返回 400")
    void calendarRejectsReversedRange() {
        BizException e = assertThrows(BizException.class,
                () -> service.calendar(USER_ID, TODAY, TODAY.minusDays(3)));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("统计：今日状态、连续天数、本周打卡数")
    void statsAggregatesThreeNumbers() {
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(new StudyCheckin());
        when(mapper.selectDatesBetween(USER_ID, TODAY.with(java.time.DayOfWeek.MONDAY), TODAY))
                .thenReturn(List.of(TODAY, TODAY.minusDays(1)));
        when(mapper.selectDatesBetween(eq(USER_ID), any(), any()))
                .thenReturn(List.of(TODAY, TODAY.minusDays(1)));

        CheckinStatsVO stats = service.stats(USER_ID, TODAY);

        assertTrue(stats.todayCheckedIn());
        assertEquals(2, stats.currentStreakDays());
        assertEquals(2, stats.weekCheckinCount());
    }

    @Test
    @DisplayName("未打卡时统计返回 false 且连续天数为 0")
    void statsWhenNoCheckin() {
        when(mapper.selectByUserAndDate(USER_ID, TODAY)).thenReturn(null);
        when(mapper.selectDatesBetween(anyLong(), any(), any())).thenReturn(List.of());

        CheckinStatsVO stats = service.stats(USER_ID, TODAY);

        assertFalse(stats.todayCheckedIn());
        assertEquals(0, stats.currentStreakDays());
        assertEquals(0, stats.weekCheckinCount());
    }
}