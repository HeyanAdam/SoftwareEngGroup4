package com.group4.kaoyan.modules.school.dto;

/** 后台新增/修改院校专业（POST/PUT /api/v1/admin/schools/{schoolId}/majors）。 */
public record SchoolMajorSaveRequest(
        String majorCode,
        String majorName,
        String degreeType,
        String collegeName,
        String examSubjects) {
}
