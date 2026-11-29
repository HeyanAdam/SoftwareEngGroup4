package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 题目（契约第 8.1 节）。
 *
 * <p>只有 {@code reviewStatus = APPROVED} 且 {@code publishStatus = PUBLISHED}
 * 且至少挂一个 PRIMARY 知识点，才允许进入推荐候选。</p>
 */
@Data
@TableName("question")
public class Question {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 题号：Q_MATH1_CALC_007_001 */
    private String questionCode;

    private String subject;

    /** SINGLE_CHOICE / MULTIPLE_CHOICE / TRUE_FALSE / SHORT_ANSWER / CALCULATION / PROOF */
    private String type;

    /** EASY / MEDIUM / HARD */
    private String difficulty;

    private String stem;

    /** 选项 JSON 原文，非选择题为 null */
    private String optionsJson;

    private String answer;

    private String explanation;

    private String sourceName;

    /** DRAFT / PENDING_REVIEW / APPROVED / REJECTED */
    private String reviewStatus;

    /** DRAFT / PUBLISHED / ARCHIVED */
    private String publishStatus;

    private Integer version;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
