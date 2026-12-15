package com.group4.kaoyan.modules.learning.listener;

import com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent;
import com.group4.kaoyan.modules.learning.dto.ChatQuestionAskedEvent;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.service.KnowledgePointResolver;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;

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
    private final LearningEventService learningEventService;
    private final KnowledgePointResolver knowledgePointResolver;
    private final Clock studyClock;

    @Value("${kaoyan.realtime-recommendation.enabled:false}")
    private boolean realtimeEnabled;

    @Async
    @EventListener
    public void onChatAnswerCompleted(ChatAnswerCompletedEvent event) {
        if (event == null || event.userId() == null || event.assistantMessageId() == null) {
            return;
        }
        try {
            if (!realtimeEnabled) {
                // 兼容开关关闭时回退到原有答疑完成推荐。
                recommendationService.generateAndPushChat(
                        event.userId(), event.assistantMessageId(), event.referencedKnowledgePointIds());
            }
        } catch (Exception e) {
            log.warn("答疑后推荐生成失败，忽略：assistantMessageId={} err={}",
                    event.assistantMessageId(), e.getMessage());
        }
    }

    /**
     * 提问落库后立即记录学习事实并给出当前知识点补充；专项练习仍由画像阈值触发。
     */
    @Async
    @EventListener
    public void onChatQuestionAsked(ChatQuestionAskedEvent event) {
        if (event == null || event.userId() == null || event.userMessageId() == null) {
            return;
        }
        try {
            recordQuestionFacts(event);
        } catch (Exception e) {
            log.warn("记录提问行为失败，忽略 userMessageId={} err={}",
                    event.userMessageId(), e.getMessage());
        }
    }

    private void recordQuestionFacts(ChatQuestionAskedEvent event) {
        Optional<KnowledgePointClassification> resolved = knowledgePointResolver.resolve(
                event.question(), java.util.List.of());
        Long kpId = resolved.map(KnowledgePointClassification::knowledgePointId).orElse(null);
        String intent = resolved.map(KnowledgePointClassification::intent).orElse(null);
        var confidence = resolved.map(KnowledgePointClassification::confidence).orElse(null);
        LocalDateTime now = LocalDateTime.now(studyClock);
        learningEventService.record(new LearningEventCommand(
                event.userId(), "CHAT_QUESTION_ASKED", "MESSAGE",
                event.userMessageId(), event.userMessageId(), kpId,
                intent, null, null,
                event.userMessageId() + ":CHAT_QUESTION_ASKED", now));
        if (kpId != null) {
            learningEventService.record(new LearningEventCommand(
                    event.userId(), "QUESTION_CLASSIFIED", "MESSAGE",
                    event.userMessageId(), event.userMessageId(), kpId,
                    intent, confidence, null,
                    event.userMessageId() + ":QUESTION_CLASSIFIED", now));
            if (realtimeEnabled && confidence != null
                    && confidence.compareTo(new BigDecimal("0.55")) >= 0) {
                recommendationService.generateAndPushQuestionKnowledgePoint(
                        event.userId(), event.userMessageId(), kpId, event.question());
            }
        }
    }
}
