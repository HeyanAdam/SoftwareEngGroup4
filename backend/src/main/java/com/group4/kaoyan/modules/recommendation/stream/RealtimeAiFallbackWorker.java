package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 规则已触发但已发布题库没有候选时的异步 AI 兜底。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeAiFallbackWorker {

    private final RecommendationEngine recommendationEngine;
    private final RecommendationService recommendationService;
    private final RecommendationMapper recommendationMapper;
    private final ChatService chatService;
    private final RealtimeAiCoordinator coordinator;
    private final Clock studyClock;

    @Async("realtimeAiExecutor")
    public void generateAsync(Long userId, KnowledgePoint point,
                              RealtimeProfileView profile, Long lastMessageId) {
        try {
            if (hasActiveRealtime(userId, point.getId())) {
                return;
            }
            ChatMessage message = lastMessageId == null ? null : chatService.findMessage(lastMessageId);
            Long sourceMessageId = message != null && userId.equals(message.getUserId())
                    ? message.getId() : 0L;
            String question = resolveQuestion(message, userId, point);

            List<UserRecommendation> generated = recommendationEngine.generateRealtimeWithAi(
                    userId, point, profile, sourceMessageId, question, 3);
            if (generated.isEmpty()) {
                log.info("AI兜底未生成可用题目 userId={} kpId={}", userId, point.getId());
                return;
            }
            // 模型调用耗时期间可能已有固定题库推荐落库，不能用慢到的 AI 批次覆盖它。
            if (hasActiveRealtime(userId, point.getId())) {
                log.info("AI兜底完成时已有实时推荐，丢弃本次批次 userId={} kpId={}",
                        userId, point.getId());
                return;
            }
            List<UserRecommendation> persisted = recommendationService.saveAndPushRealtime(
                    userId, point, profile, lastMessageId, generated);
            log.info("AI兜底实时推荐已生成 userId={} kpId={} count={}",
                    userId, point.getId(), persisted.size());
        } catch (Exception e) {
            log.warn("AI兜底实时推荐失败 userId={} kpId={} err={}",
                    userId, point.getId(), e.getMessage());
        } finally {
            coordinator.finish(userId, point.getId());
        }
    }

    private boolean hasActiveRealtime(Long userId, Long knowledgePointId) {
        LocalDateTime now = LocalDateTime.now(studyClock);
        List<UserRecommendation> active = recommendationMapper
                .selectActiveByUserSceneAndKnowledgePoint(
                        userId, "REALTIME_PROFILE", knowledgePointId, now);
        return active != null && !active.isEmpty();
    }

    private static String resolveQuestion(ChatMessage message, Long userId, KnowledgePoint point) {
        if (message != null && userId.equals(message.getUserId())
                && "user".equalsIgnoreCase(message.getRole())
                && message.getContent() != null && !message.getContent().isBlank()) {
            String content = message.getContent().trim();
            return content.length() > 600 ? content.substring(0, 600) : content;
        }
        return "请围绕知识点「" + point.getName() + "」出题，重点检查概念辨析、成立条件和基础应用。";
    }
}
