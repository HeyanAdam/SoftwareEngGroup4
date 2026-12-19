package com.group4.kaoyan.modules.noticecalendar.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 后台新建/修改通知（POST /api/v1/admin/notices、PUT /api/v1/admin/notices/{id}）。 */
public record NoticeSaveRequest(
        @NotBlank(message = "通知标题不能为空")
        @Size(max = 200, message = "通知标题不能超过 200 字")
        String title,
        @NotBlank(message = "通知分类不能为空")
        @Size(max = 32, message = "通知分类不能超过 32 字")
        String category,
        Long schoolId,
        @Size(max = 500, message = "通知摘要不能超过 500 字")
        String summary,
        @NotBlank(message = "通知正文不能为空")
        @Size(max = 50000, message = "通知正文不能超过 50000 字")
        String content,
        @Size(max = 1000, message = "来源地址不能超过 1000 位")
        String sourceUrl) {
}
