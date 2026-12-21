package com.group4.kaoyan.modules.learning.event;

import java.time.LocalDateTime;

/**
 * 本次事务成功提交了一条答错学习事件。
 *
 * <p>事件只在学习事件首次插入时发布，并由事务提交后的监听器消费，
 * 保证即时推荐查询错题记录时一定能够看到本次答题结果。</p>
 */
public record WrongAnswerRecordedEvent(
        Long userId,
        Long knowledgePointId,
        Long attemptId,
        LocalDateTime occurredAt) {
}
