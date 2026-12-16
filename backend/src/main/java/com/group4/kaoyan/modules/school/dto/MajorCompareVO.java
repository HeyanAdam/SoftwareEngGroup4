package com.group4.kaoyan.modules.school.dto;

/**
 * 多校对比的一列（GET /api/v1/schools/compare?schoolMajorIds=12,15,18）。
 *
 * <p>字段刻意与 {@link SchoolMajorVO} 对齐，前端可以直接按列渲染表格。</p>
 */
public record MajorCompareVO(
        Long schoolMajorId,
        Long schoolId,
        String schoolName,
        String province,
        String city,
        String level,
        String majorCode,
        String majorName,
        String degreeType,
        /** 最近一个有数据的年份；没有数据时为 null */
        Integer latestYear,
        Integer retestLine,
        Integer nationalLine,
        Integer plannedEnrollment,
        Integer admitCount,
        Integer applicants,
        Integer lowestAdmittedScore,
        Integer avgAdmittedScore,
        Double ratio,
        String sourceUrl,
        /** RETEST=院系复试线 / SCHOOL=学校门类线 / NATIONAL=国家线 / null=未收录 */
        String lineType) {
}
