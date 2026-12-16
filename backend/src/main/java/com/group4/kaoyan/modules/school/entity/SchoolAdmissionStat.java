package com.group4.kaoyan.modules.school.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 院校专业历年招生统计（V32 school_admission_stat）。
 *
 * <p>缺数据一律写 {@code null}，不用 0 或估算值占位：前端把 null 显示成「—」，
 * 答辩时不会把 0 分误读成真实分数线。</p>
 */
@Data
@TableName("school_admission_stat")
public class SchoolAdmissionStat {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long schoolMajorId;

    private Integer year;

    private Integer plannedEnrollment;

    private Integer applicants;

    private Integer admitCount;

    /** 复试线（院线） */
    private Integer retestLine;

    /** 国家线（工学 A 类） */
    private Integer nationalLine;

    /**
     * 分数线口径，避免把学校门类线当成院系线展示：
     * {@code RETEST} 院系复试线 / {@code SCHOOL} 学校门类线 / {@code NATIONAL} 国家线。
     */
    private String lineType;

    private Integer lowestAdmittedScore;

    private Integer avgAdmittedScore;

    /** 数据来源，必填口径：答辩会被追问 */
    private String sourceUrl;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
