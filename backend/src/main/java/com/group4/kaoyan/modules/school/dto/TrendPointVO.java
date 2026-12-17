package com.group4.kaoyan.modules.school.dto;

/** 趋势图单点（GET /api/v1/school-majors/{id}/trend?years=3），按年份升序返回。 */
public record TrendPointVO(
        Integer year,
        Integer retestLine,
        Integer nationalLine,
        Integer admitCount,
        Integer applicants,
        Double ratio) {
}
