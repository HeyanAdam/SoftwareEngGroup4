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
    /** 来源：PRACTICE / MOCK / CHAT（V30 公共列）。 */
    private String source;
    /** 来源明细主键，如 mock_paper.id。 */
    private Long sourceRefId;
    /** 手动标记已掌握：1=已掌握（V30 公共列）。 */
    private Boolean mastered;
    /** 最近一次答错时间，错题本按它倒序（V30 公共列）。 */
    private LocalDateTime lastWrongAt;
}
