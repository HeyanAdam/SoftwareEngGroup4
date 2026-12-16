package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanCalendar;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanCalendarMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.today.port.TodayNoticeItem;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 丁对 {@code TodayNoticeSource} 的实现测试（契约 §6.3 要求覆盖三条）：
 * 空数据返回空列表、只取本人相关节点、超过 5 条要截断。
 *
 * <p>「只取本人」落在 SQL 上（按 user_study_goal.exam_year 过滤、只看 PUBLISHED），
 * 所以这里抓 wrapper 断言条件片段，而不是只数返回条数。</p>
 */
class TodayNoticeSourceImplTest {

    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-12-16T02:00:00Z"), ZoneId.of("Asia/Shanghai"));
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 16);

    private KaoyanNoticeMapper noticeMapper;
    private KaoyanCalendarMapper calendarMapper;
    private JdbcTemplate jdbcTemplate;
    private TodayNoticeSourceImpl source;

    @BeforeEach
    void setUp() {
        // 单测没有 Spring/MyBatis 启动流程，lambda 条件要先手工注册表信息才能拼出 SQL
        MapperBuilderAssistant assistant =
                new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, KaoyanNotice.class);
        TableInfoHelper.initTableInfo(assistant, KaoyanCalendar.class);

        noticeMapper = mock(KaoyanNoticeMapper.class);
        calendarMapper = mock(KaoyanCalendarMapper.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        source = new TodayNoticeSourceImpl(noticeMapper, calendarMapper, jdbcTemplate, CLOCK);
    }

    @Test
    @DisplayName("没有任何通知和日历节点时返回空列表，不是 null")
    void emptyDataReturnsEmptyList() {
        when(jdbcTemplate.queryForList(anyString(), eq(Integer.class), anyLong())).thenReturn(List.of());
        when(noticeMapper.selectList(any())).thenReturn(List.of());
        when(calendarMapper.selectList(any())).thenReturn(List.of());

        List<TodayNoticeItem> items = source.loadForToday(10L);

        assertNotNull(items, "实现不允许返回 null，否则今日页要额外判空");
        assertTrue(items.isEmpty());
    }

    @Test
    @DisplayName("userId 为空时不查库，直接给空列表")
    void nullUserSkipsQuery() {
        assertTrue(source.loadForToday(null).isEmpty());
        verify(jdbcTemplate, never()).queryForList(anyString(), eq(Integer.class), anyLong());
        verify(noticeMapper, never()).selectList(any());
        verify(calendarMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("只取本人：日历按本人备考年份过滤")
    void calendarFiltersByOwnExamYear() {
        when(jdbcTemplate.queryForList(anyString(), eq(Integer.class), eq(10L))).thenReturn(List.of(2027));
        when(noticeMapper.selectList(any())).thenReturn(List.of());
        when(calendarMapper.selectList(any())).thenReturn(List.of());

        source.loadForToday(10L);

        String sql = calendarSql();
        assertTrue(sql.contains("year ="), "备考 2027 的学生只应看到 2027 的节点");
        assertTrue(sql.contains("publish_status"), "草稿节点不能进今日页");
        assertTrue(sql.contains("start_date >="), "只应该取今天及以后的节点");
        verify(jdbcTemplate).queryForList(anyString(), eq(Integer.class), eq(10L));
    }

    @Test
    @DisplayName("没建目标（exam_year 查不到）时日历不加年份条件，仍只查已发布")
    void withoutStudyGoalKeepsPublishFilterOnly() {
        when(jdbcTemplate.queryForList(anyString(), eq(Integer.class), eq(10L))).thenReturn(List.of());
        when(noticeMapper.selectList(any())).thenReturn(List.of());
        when(calendarMapper.selectList(any())).thenReturn(List.of());

        source.loadForToday(10L);

        String sql = calendarSql();
        assertFalse(sql.contains("year ="), "没有备考年份时不能凭空拼一个年份条件");
        assertTrue(sql.contains("publish_status"), "无论何种情况草稿节点都不能进今日页");
    }

    @Test
    @DisplayName("超过 5 条时按日期升序截断到 5 条")
    void truncatesToFiveSortedByDate() {
        when(jdbcTemplate.queryForList(anyString(), eq(Integer.class), eq(10L))).thenReturn(List.of(2027));

        // 3 条通知（最近 7 天）+ 4 条日历节点（未来）
        when(noticeMapper.selectList(any())).thenReturn(List.of(
                notice(1L, "报名公告", TODAY.minusDays(1).atTime(9, 0)),
                notice(2L, "院校通知", TODAY.minusDays(3).atTime(9, 0)),
                notice(3L, "考试安排", TODAY.minusDays(6).atTime(9, 0))));
        when(calendarMapper.selectList(any())).thenReturn(List.of(
                calendar(11L, "预报名", TODAY.plusDays(9)),
                calendar(12L, "正式报名", TODAY.plusDays(20)),
                calendar(13L, "网上确认", TODAY.plusDays(40)),
                calendar(14L, "初试", TODAY.plusDays(60))));

        List<TodayNoticeItem> items = source.loadForToday(10L);

        assertEquals(5, items.size(), "最多 5 条，多的要截掉");
        assertEquals(List.of(3L, 2L, 1L, 11L, 12L), items.stream().map(TodayNoticeItem::id).toList(),
                "按日期升序：6 天前的通知排最前，60 天后的初试被截掉");
        assertEquals(-6, items.get(0).daysLeft(), "已发布的通知 daysLeft 为负数");
        assertEquals(9, items.get(3).daysLeft());
    }

    private String calendarSql() {
        ArgumentCaptor<AbstractWrapper> captor = ArgumentCaptor.forClass(AbstractWrapper.class);
        verify(calendarMapper).selectList(captor.capture());
        return captor.getValue().getSqlSegment();
    }

    private KaoyanNotice notice(Long id, String title, LocalDateTime publishAt) {
        KaoyanNotice n = new KaoyanNotice();
        n.setId(id);
        n.setTitle(title);
        n.setCategory("POLICY");
        n.setPublishStatus("PUBLISHED");
        n.setPublishAt(publishAt);
        return n;
    }

    private KaoyanCalendar calendar(Long id, String title, LocalDate startDate) {
        KaoyanCalendar c = new KaoyanCalendar();
        c.setId(id);
        c.setYear(2027);
        c.setStage("报名");
        c.setTitle(title);
        c.setStartDate(startDate);
        c.setPublishStatus("PUBLISHED");
        return c;
    }
}
