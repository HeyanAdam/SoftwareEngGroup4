package com.group4.kaoyan.modules.learning.dto;

/**
 * 用户问题已经成功落库。实时画像只依赖这个事实，不依赖大模型是否成功回答。
 */
public record ChatQuestionAskedEvent(
        Long userId,
        Long conversationId,
        Long userMessageId,
        String question) {
}
