package com.group4.kaoyan.modules.school.dto;

/**
 * 单年招生统计。缺数据字段为 null，前端显示「—」，不用 0 占位。
 *
 * @param ratio 报录比 = applicants / admitCount，任一为空时为 null
 */
public record AdmissionStatVO(
        Integer year,
        Integer plannedEnrollment,
        Integer applicants,
        Integer admitCount,
        Integer retestLine,
        Integer nationalLine,
        Integer lowestAdmittedScore,
        Integer avgAdmittedScore,
        String sourceUrl,
        Double ratio,
        /** RETEST=院系复试线 / SCHOOL=学校门类线 / NATIONAL=国家线 / null=未收录 */
        String lineType) {
}
