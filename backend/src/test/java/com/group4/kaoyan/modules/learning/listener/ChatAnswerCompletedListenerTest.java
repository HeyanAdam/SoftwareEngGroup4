package com.group4.kaoyan.modules.learning.listener;

import com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent;
import com.group4.kaoyan.modules.learning.dto.ChatQuestionAskedEvent;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.service.KnowledgePointResolver;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("答疑完成监听器")
class ChatAnswerCompletedListenerTest {

    private RecommendationService recommendationService;
    private LearningEventService learningEventService;
    private KnowledgePointResolver knowledgePointResolver;
    private ChatAnswerCompletedListener listener;

    @BeforeEach
    void setUp() {
        recommendationService = mock(RecommendationService.class);
        learningEventService = mock(LearningEventService.class);
        knowledgePointResolver = mock(KnowledgePointResolver.class);
        LocalDateTime now = LocalDateTime.of(2026, 12, 3, 10, 0);
        listener = new ChatAnswerCompletedListener(
                recommendationService,
                learningEventService,
                knowledgePointResolver,
                Clock.fixed(now.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8)));
    }

    @Test
    @DisplayName("把 userId 与知识点显式传给推荐服务")
    void delegatesToRecommendationService() {
        listener.onChatAnswerCompleted(event());

        verify(recommendationService).generateAndPushChat(7L, 200L, List.of(5L));
    }

    @Test
    @DisplayName("推荐失败被吞掉,不影响答疑")
    void swallowsFailure() {
        when(recommendationService.generateAndPushChat(anyLong(), anyLong(), any()))
                .thenThrow(new IllegalStateException("boom"));

        assertDoesNotThrow(() -> listener.onChatAnswerCompleted(event()));
    }

    @Test
    @DisplayName("实时模式不再按每条 AI 回答生成推荐")
    void realtimeModeDoesNotGeneratePerMessageRecommendation() {
        ReflectionTestUtils.setField(listener, "realtimeEnabled", true);

        listener.onChatAnswerCompleted(event());

        verifyNoInteractions(recommendationService);
    }

    @Test
    @DisplayName("用户问题落库即记录行为，不等待 AI 回答成功")
    void recordsQuestionAskedBeforeAnswerCompletes() {
        ReflectionTestUtils.setField(listener, "realtimeEnabled", true);

        listener.onChatQuestionAsked(new ChatQuestionAskedEvent(7L, 10L, 100L, "极限怎么求？"));

        verify(learningEventService).record(argThat(command ->
                "CHAT_QUESTION_ASKED".equals(command.eventType())));
    }

    @Test
    @DisplayName("问题识别出知识点后立即生成知识点补充，不等待画像阈值")
    void questionImmediatelyGeneratesKnowledgePointRecommendation() {
        ReflectionTestUtils.setField(listener, "realtimeEnabled", true);
        when(knowledgePointResolver.resolve(eq("洛必达法则怎么用？"), anyList()))
                .thenReturn(Optional.of(new KnowledgePointClassification(
                        5L, ConfusionType.CONCEPT_MISSING.name(), new BigDecimal("0.90"))));

        listener.onChatQuestionAsked(new ChatQuestionAskedEvent(7L, 10L, 100L, "洛必达法则怎么用？"));

        verify(recommendationService).generateAndPushQuestionKnowledgePoint(
                7L, 100L, 5L, "洛必达法则怎么用？");
    }

    private ChatAnswerCompletedEvent event() {
        return new ChatAnswerCompletedEvent(7L, 10L, 100L, 200L,
                "问题", "回答", List.of(), List.of(5L));
    }
}
