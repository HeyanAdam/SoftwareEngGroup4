package com.group4.kaoyan.modules.learning.listener;

import com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 答疑完成后异步生成并推送推荐。
 *
 * <p>推荐是增强能力：任何异常只记 WARN，绝不影响答疑结果；事件已显式携带 userId，
 * 本监听器不读取登录态。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatAnswerCompletedListener {

    private final RecommendationService recommendationService;

    @Async
    @EventListener
    public void onChatAnswerCompleted(ChatAnswerCompletedEvent event) {
        if (event == null || event.userId() == null || event.assistantMessageId() == null) {
            return;
        }
        try {
            recommendationService.generateAndPushChat(
                    event.userId(), event.assistantMessageId(), event.referencedKnowledgePointIds());
        } catch (Exception e) {
            log.warn("答疑后推荐生成失败，忽略：assistantMessageId={} err={}",
                    event.assistantMessageId(), e.getMessage());
        }
    }
}
