package com.group4.kaoyan.modules.noticecalendar.dto;

import java.time.LocalDate;

/** 考研日历节点（GET /api/v1/kaoyan-calendar）。纯日期用 yyyy-MM-dd。 */
public record CalendarItemVO(
        Long id,
        Integer year,
        String stage,
        String title,
        LocalDate startDate,
        LocalDate endDate,
        String content,
        Long noticeId) {
}
