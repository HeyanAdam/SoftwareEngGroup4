package com.group4.kaoyan.modules.school.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** 后台新增/修改某专业某年招生统计（PUT /api/v1/admin/school-majors/{id}/stats/{year}）。 */
public record AdmissionStatSaveRequest(
        @Min(value = 0, message = "计划招生人数不能为负数")
        Integer plannedEnrollment,
        @Min(value = 0, message = "报考人数不能为负数")
        Integer applicants,
        @Min(value = 0, message = "录取人数不能为负数")
        Integer admitCount,
        @Min(value = 0, message = "复试线不能为负数")
        Integer retestLine,
        @Min(value = 0, message = "国家线不能为负数")
        Integer nationalLine,
        @Min(value = 0, message = "最低录取分不能为负数")
        Integer lowestAdmittedScore,
        @Min(value = 0, message = "平均录取分不能为负数")
        Integer avgAdmittedScore,
        @Size(max = 1000, message = "来源地址不能超过 1000 位")
        String sourceUrl) {
}
