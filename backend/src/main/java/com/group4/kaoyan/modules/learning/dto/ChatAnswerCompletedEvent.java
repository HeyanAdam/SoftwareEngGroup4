package com.group4.kaoyan.modules.learning.dto;

import java.util.List;

/**
 * 答疑完成事件。由聊天流在 COMPLETED 后发布，供推荐链路消费。
 *
 * <p>聊天后台线程没有 {@code StpUtil}，因此 userId 显式携带，消费者不得读取登录态。</p>
 */
public record ChatAnswerCompletedEvent(
        Long userId,
        Long conversationId,
        Long userMessageId,
        Long assistantMessageId,
        String question,
        String answer,
        List<Long> referencedDocumentIds,
        List<Long> referencedKnowledgePointIds) {
}
