package com.group4.kaoyan.modules.noticecalendar.dto;

/** 后台新建/修改通知（POST /api/v1/admin/notices、PUT /api/v1/admin/notices/{id}）。 */
public record NoticeSaveRequest(
        String title,
        String category,
        Long schoolId,
        String summary,
        String content,
        String sourceUrl) {
}
