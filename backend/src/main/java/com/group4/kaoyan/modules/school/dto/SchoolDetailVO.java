package com.group4.kaoyan.modules.school.dto;

import java.util.List;

/** 院校详情（GET /api/v1/schools/{schoolId}）：院校信息 + 专业 + 近三年统计。 */
public record SchoolDetailVO(
        Long id,
        String name,
        String province,
        String city,
        String level,
        String schoolType,
        String intro,
        List<SchoolMajorVO> majors) {
}
