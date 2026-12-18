package com.group4.kaoyan.modules.school.dto;

/** 后台新增/修改院校（POST/PUT /api/v1/admin/schools）。 */
public record SchoolSaveRequest(
        String name,
        String province,
        String city,
        String level,
        String schoolType,
        String intro,
        String publishStatus) {
}
