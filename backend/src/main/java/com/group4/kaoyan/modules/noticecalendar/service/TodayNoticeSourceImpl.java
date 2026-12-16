package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanCalendar;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanCalendarMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.today.port.TodayNoticeItem;
import com.group4.kaoyan.modules.today.port.TodayNoticeSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 今日页「通知 / 日历」数据源（丁实现，乙消费）。
 *
 * <p>约束对齐 {@code TodayNoticeSource} 的 Javadoc：只读、不写库、不发消息；
 * 最多 5 条、按日期升序；空数据返回 {@code List.of()}，绝不返回 null；
 * 不走 deepLink（今日页 notices[] 不加 deepLink）。</p>
 *
 * <p>「只取本人」的落点：日历节点按 {@code user_study_goal.exam_year} 过滤，
 * 备考 2027 的学生不会看到 2028 的报名节点；通知是面向全体的政策信息，不按用户切分。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TodayNoticeSourceImpl implements TodayNoticeSource {

    private static final int MAX_ITEMS = 5;
    private static final int NOTICE_LOOKBACK_DAYS = 7;

    private final KaoyanNoticeMapper noticeMapper;
    private final KaoyanCalendarMapper calendarMapper;
    private final JdbcTemplate jdbcTemplate;
    private final Clock studyClock;

    @Override
    public List<TodayNoticeItem> loadForToday(Long userId) {
        if (userId == null) {
            return List.of();
        }
        LocalDate today = LocalDate.now(studyClock);
        List<TodayNoticeItem> items = new ArrayList<>();
        items.addAll(recentNotices(today));
        items.addAll(upcomingCalendar(today, examYearOf(userId)));
        return items.stream()
                .sorted(Comparator.comparing(TodayNoticeItem::date))
                .limit(MAX_ITEMS)
                .toList();
    }

    private List<TodayNoticeItem> recentNotices(LocalDate today) {
        LocalDateTime from = today.minusDays(NOTICE_LOOKBACK_DAYS).atStartOfDay();
        List<KaoyanNotice> notices = noticeMapper.selectList(Wrappers.<KaoyanNotice>lambdaQuery()
                .eq(KaoyanNotice::getPublishStatus, "PUBLISHED")
                .ge(KaoyanNotice::getPublishAt, from)
                .orderByDesc(KaoyanNotice::getPublishAt)
                .last("LIMIT " + MAX_ITEMS));
        return notices.stream()
                .filter(n -> n.getPublishAt() != null)
                .map(n -> {
                    LocalDate date = n.getPublishAt().toLocalDate();
                    return new TodayNoticeItem(n.getId(), "NOTICE", n.getTitle(), date,
                            (int) ChronoUnit.DAYS.between(today, date));
                })
                .toList();
    }

    private List<TodayNoticeItem> upcomingCalendar(LocalDate today, Integer examYear) {
        List<KaoyanCalendar> nodes = calendarMapper.selectList(Wrappers.<KaoyanCalendar>lambdaQuery()
                .eq(KaoyanCalendar::getPublishStatus, "PUBLISHED")
                .ge(KaoyanCalendar::getStartDate, today)
                .eq(examYear != null, KaoyanCalendar::getYear, examYear)
                .orderByAsc(KaoyanCalendar::getStartDate)
                .last("LIMIT " + MAX_ITEMS));
        return nodes.stream()
                .filter(n -> n.getStartDate() != null)
                .map(n -> new TodayNoticeItem(n.getId(), "CALENDAR", n.getTitle(), n.getStartDate(),
                        (int) ChronoUnit.DAYS.between(today, n.getStartDate())))
                .toList();
    }

    /** 备考年份：查不到（没建目标、表结构差异）时返回 null，日历就不按年份过滤。 */
    private Integer examYearOf(Long userId) {
        try {
            List<Integer> years = jdbcTemplate.queryForList(
                    "SELECT exam_year FROM user_study_goal WHERE user_id = ? AND deleted = 0 "
                            + "ORDER BY id DESC LIMIT 1", Integer.class, userId);
            return years.isEmpty() ? null : years.get(0);
        } catch (DataAccessException e) {
            log.debug("读取备考年份失败，日历不按年份过滤：{}", e.getMessage());
            return null;
        }
    }
}
