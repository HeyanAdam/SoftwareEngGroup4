package com.group4.kaoyan.modules.user.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 备考目标读写参数。
 */
public record StudyGoalDTO(
        Long targetSchoolId,
        @Size(max = 100, message = "目标院校名称不能超过 100 位")
        String targetSchoolName,
        @Size(max = 100, message = "目标专业不能超过 100 位")
        String targetMajor,
        @DecimalMin(value = "0", message = "目标总分不能为负数")
        BigDecimal targetScore,
        Object targetSubjectScores,
        @Min(value = 2000, message = "考试年度不合法")
        @Max(value = 2100, message = "考试年度不合法")
        Integer examYear,
        LocalDate examDate,
        @Min(value = 1, message = "计划类型不合法")
        Integer planType,
        @Min(value = 0, message = "目标状态不合法")
        Integer status,
        @Size(max = 500, message = "备注不能超过 500 字")
        String remark
) {
}
