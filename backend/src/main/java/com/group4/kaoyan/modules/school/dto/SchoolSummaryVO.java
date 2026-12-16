package com.group4.kaoyan.modules.school.dto;

import java.util.List;

/** 院校列表项（GET /api/v1/schools）。 */
public record SchoolSummaryVO(
        Long id,
        String name,
        String province,
        String city,
        String level,
        String schoolType,
        String intro,
        List<String> majorNames,
        /** 该校专业近三年复试线的最低值，全为空时返回 null */
        Integer minRetestLine,
        /** 上面这个分数线所属年份，便于前端标注「2025 年线」 */
        Integer latestYear,
        /** 同一年份的国家线（A 区工学），用于院校未单独公布院线时兜底展示 */
        Integer nationalLine,
        /** true 表示该校该专业没有单独划院线（或院线等于国家线），前端标注「按国家线」 */
        boolean followsNationalLine,
        /**
         * 上面这个分数的口径：{@code RETEST} 院系复试线 / {@code SCHOOL} 学校门类线 /
         * {@code NATIONAL} 国家线 / {@code null} 未收录（自划线院校院线未公布）。
         */
        String lineType) {
}
