package com.group4.kaoyan.modules.school.dto;

/** 后台新增/修改某专业某年招生统计（PUT /api/v1/admin/school-majors/{id}/stats/{year}）。 */
public record AdmissionStatSaveRequest(
        Integer plannedEnrollment,
        Integer applicants,
        Integer admitCount,
        Integer retestLine,
        Integer nationalLine,
        Integer lowestAdmittedScore,
        Integer avgAdmittedScore,
        String sourceUrl) {
}
