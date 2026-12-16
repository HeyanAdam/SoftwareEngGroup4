package com.group4.kaoyan.modules.noticecalendar.dto;

import java.time.OffsetDateTime;

/**
 * 通知列表项（GET /api/v1/notices）。时间统一带时区的 ISO 8601（+08:00），
 * 避免浏览器按 UTC 解析后差 8 小时。
 */
public record NoticeSummaryVO(
        Long id,
        String title,
        String category,
        Long schoolId,
        String schoolName,
        String summary,
        OffsetDateTime publishAt) {
}
