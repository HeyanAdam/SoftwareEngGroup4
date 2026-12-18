package com.group4.kaoyan.modules.noticecalendar.dto;

import java.time.OffsetDateTime;

/**
 * 通知详情（GET /api/v1/notices/{id}）。未发布的通知对学生返回 404。
 *
 * <p>{@code deepLink} 可为 null（政策类通知没有站内跳转目标），给出时一定落在契约六种类型内。</p>
 */
public record NoticeDetailVO(
        Long id,
        String title,
        String category,
        Long schoolId,
        String schoolName,
        String summary,
        String content,
        String sourceUrl,
        String publishStatus,
        OffsetDateTime publishAt,
        OffsetDateTime updateTime,
        NoticeDeepLinkVO deepLink) {
}
