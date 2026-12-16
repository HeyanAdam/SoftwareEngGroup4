package com.group4.kaoyan.modules.interview.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 复试题库题目（interview_question）。
 *
 * <p>{@code referencePoints} 是评分参考要点，只入库、只在分析 Prompt 中使用，
 * 任何面向学生的 DTO 都不得携带该字段。</p>
 */
@Data
public class InterviewQuestion {

    public static final String PUBLISHED = "PUBLISHED";

    private Long id;
    private String subject;
    private String category;
    private String content;
    /** 评分参考要点，不返回学生 */
    private String referencePoints;
    private String difficulty;
    private Integer prepareSeconds;
    private Integer answerSeconds;
    private String publishStatus;
    private LocalDateTime createTime;
}
