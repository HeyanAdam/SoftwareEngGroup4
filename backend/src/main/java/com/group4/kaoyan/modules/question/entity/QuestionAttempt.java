package com.group4.kaoyan.modules.question.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 题目尝试 (question_attempt)。同一用户同一推荐只允许一条，唯一键兜底。
 */
@Data
public class QuestionAttempt {

    private Long id;
    private Long userId;
    private Long questionId;
    private Long recommendationId;
    private Long taskId;
    private String answer;
    private Boolean correct;
    /** {@link com.group4.kaoyan.modules.question.constant.AttemptStatus} */
    private String status;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    private Integer durationSeconds;
}
