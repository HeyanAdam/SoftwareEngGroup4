package com.group4.kaoyan.modules.noticecalendar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.modules.noticecalendar.dto.CalendarItemVO;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanCalendar;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanCalendarMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/** 考研日历查询：只返回 PUBLISHED，按开始日期升序。 */
@Service
@RequiredArgsConstructor
public class CalendarQueryService {

    private final KaoyanCalendarMapper calendarMapper;

    public List<CalendarItemVO> list(Integer year) {
        Integer targetYear = year;
        if (targetYear == null) {
            List<KaoyanCalendar> all = calendarMapper.selectList(Wrappers.<KaoyanCalendar>lambdaQuery()
                    .eq(KaoyanCalendar::getPublishStatus, "PUBLISHED"));
            targetYear = all.stream().map(KaoyanCalendar::getYear)
                    .filter(java.util.Objects::nonNull)
                    .max(Integer::compareTo).orElse(null);
        }
        if (targetYear == null) {
            return List.of();
        }
        List<KaoyanCalendar> nodes = calendarMapper.selectList(Wrappers.<KaoyanCalendar>lambdaQuery()
                .eq(KaoyanCalendar::getPublishStatus, "PUBLISHED")
                .eq(KaoyanCalendar::getYear, targetYear));
        return nodes.stream()
                .sorted(Comparator.comparing(KaoyanCalendar::getStartDate,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .map(n -> new CalendarItemVO(n.getId(), n.getYear(), n.getStage(), n.getTitle(),
                        n.getStartDate(), n.getEndDate(), n.getContent(), n.getNoticeId()))
                .toList();
    }
}
