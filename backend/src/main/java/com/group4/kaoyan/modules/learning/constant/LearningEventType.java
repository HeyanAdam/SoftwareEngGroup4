package com.group4.kaoyan.modules.learning.constant;

/**
 * 学习事件类型（成员 D 契约 §7.1）。
 *
 * <p>事件是知识点状态的唯一证据来源：只有事件首次插入（created=true）时才允许更新状态，
 * 避免异步推送与 REST 兜底重复加分。</p>
 */
public enum LearningEventType {
    QUESTION_ASKED,
    QUESTION_CLASSIFIED,
    FOLLOW_UP_ASKED,
    ANSWER_HELPFUL,
    ANSWER_NOT_HELPFUL,
    RECOMMENDATION_IMPRESSION,
    RECOMMENDATION_CLICKED,
    RECOMMENDATION_ACCEPTED,
    RECOMMENDATION_DISMISSED,
    EXERCISE_STARTED,
    EXERCISE_COMPLETED,
    EXERCISE_CORRECT,
    EXERCISE_WRONG,
    TASK_COMPLETED
}
