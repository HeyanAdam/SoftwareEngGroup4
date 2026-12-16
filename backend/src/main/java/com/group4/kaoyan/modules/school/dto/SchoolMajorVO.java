package com.group4.kaoyan.modules.school.dto;

import java.util.List;

/** 院校专业（含近三年统计），GET /api/v1/school-majors/{id} 与详情页共用。 */
public record SchoolMajorVO(
        Long id,
        Long schoolId,
        String schoolName,
        String province,
        String level,
        String majorCode,
        String majorName,
        String degreeType,
        String collegeName,
        String examSubjects,
        List<AdmissionStatVO> admissionStats) {
}
