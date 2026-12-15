package com.group4.kaoyan.modules.today.port;

import java.time.LocalDate;

/**
 * 今日页「通知 / 日历」分区的跨模块数据项（契约 §5.2 {@code notices[]}）。
 *
 * <p>字段与 {@code GET /api/v1/today/overview} 的 {@code notices} 完全一致，
 * 不做二次包装；分数线、公告等新品类只能通过 {@code category} 扩展，不改字段名。</p>
 *
 * @param id       条目主键：{@code CALENDAR} 取 {@code kaoyan_calendar.id}，
 *                 {@code NOTICE} 取 {@code kaoyan_notice.id}
 * @param category 品类：{@code CALENDAR} 考研日历节点 / {@code NOTICE} 政策通知
 * @param title    展示标题，最长 128 字符
 * @param date     节点或发布日期，格式 {@code yyyy-MM-dd}
 * @param daysLeft 距今天数（今天为 0，已过期为负数），前端直接展示，不在页面里再算
 */
public record TodayNoticeItem(
        Long id,
        String category,
        String title,
        LocalDate date,
        Integer daysLeft) {
}
