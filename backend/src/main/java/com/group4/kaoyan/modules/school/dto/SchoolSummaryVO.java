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
        Integer latestYear) {
}
