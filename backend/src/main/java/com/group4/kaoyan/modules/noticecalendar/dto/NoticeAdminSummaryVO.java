package com.group4.kaoyan.modules.noticecalendar.dto;

import java.time.OffsetDateTime;

/**
 * 后台通知列表项：比学生端多 {@code publishStatus} 与更新时间。
 *
 * <p>学生端 VO 故意不带状态字段——学生能看到的只有已发布，多一个字段只会误导前端。</p>
 */
public record NoticeAdminSummaryVO(
        Long id,
        String title,
        String category,
        Long schoolId,
        String schoolName,
        String summary,
        String publishStatus,
        OffsetDateTime publishAt,
        OffsetDateTime updateTime) {
}
