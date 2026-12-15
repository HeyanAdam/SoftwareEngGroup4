package com.group4.kaoyan.modules.recommendation.service;

import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.KnowledgePointClassification;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.service.KnowledgePointResolver;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.studyplan.mapper.StudyTaskMapper;
import com.group4.kaoyan.modules.user.mapper.UserProfileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("CHAT 推荐链路")
class ChatRecommendationFlowTest {

    private static final Long USER_ID = 10001L;
    private static final Long OTHER_USER = 20002L;
    private static final Long MESSAGE_ID = 200L;
    private static final Long KP_ID = 5L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 12);

    private ChatService chatService;
    private KnowledgePointMapper knowledgePointMapper;
    private LearningEventService learningEventService;
    private KnowledgeStateService knowledgeStateService;
    private KnowledgePointResolver resolver;
    private QuestionRecommendationService questionRecommendationService;
    private AiChatQuestionService aiChatQuestionService;
    private RecommendationEngine engine;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        learningEventService = mock(LearningEventService.class);
        knowledgeStateService = mock(KnowledgeStateService.class);
        resolver = mock(KnowledgePointResolver.class);
        questionRecommendationService = mock(QuestionRecommendationService.class);
        aiChatQuestionService = mock(AiChatQuestionService.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        engine = new RecommendationEngine(mock(StudyTaskMapper.class), chatService,
                mock(UserProfileMapper.class), knowledgePointMapper, learningEventService,
                knowledgeStateService, resolver, questionRecommendationService,
                aiChatQuestionService, clock);
    }

    @Test
    @DisplayName("消息不属于当前用户 → 空结果,不写事件")
    void rejectsForeignMessage() {
        when(chatService.findMessage(MESSAGE_ID)).thenReturn(message(OTHER_USER));

        assertTrue(engine.generateCHAT(USER_ID, MESSAGE_ID, List.of()).isEmpty());
        verifyNoInteractions(learningEventService);
    }

    @Test
    @DisplayName("知识点识别为空 → AI 仍按原问题兜底出知识点复习")
    void returnsFallbackWhenUnresolved() {
        when(chatService.findMessage(MESSAGE_ID)).thenReturn(message(USER_ID));
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.empty());

        List<UserRecommendation> result = engine.generateCHAT(USER_ID, MESSAGE_ID, List.of());

        assertEquals(1, result.size());
        assertEquals("KNOWLEDGE_POINT", result.get(0).getType());
        verifyNoInteractions(learningEventService);
    }

    @Test
    @DisplayName("低置信度(<0.55) → 不写事件，仍给知识点复习兜底")
    void ignoresLowConfidence() {
        stubMessageAndPoint();
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(
                new KnowledgePointClassification(KP_ID, ConfusionType.UNKNOWN.name(), new BigDecimal("0.40"))));

        List<UserRecommendation> result = engine.generateCHAT(USER_ID, MESSAGE_ID, List.of());

        assertEquals(1, result.size());
        assertEquals("KNOWLEDGE_POINT", result.get(0).getType());
        verifyNoInteractions(learningEventService);
    }

    @Test
    @DisplayName("中置信度(0.60~0.75) → 只出知识点复习,不查题库")
    void mediumConfidenceSkipsQuestionBank() {
        stubMessageAndPoint();
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(
                new KnowledgePointClassification(KP_ID, ConfusionType.CONCEPT_MISSING.name(),
                        new BigDecimal("0.60"))));
        stubEvents(false);

        List<UserRecommendation> result = engine.generateCHAT(USER_ID, MESSAGE_ID, List.of());

        assertEquals(1, result.size());
        assertEquals("KNOWLEDGE_POINT", result.get(0).getType());
        assertEquals(KP_ID, result.get(0).getKnowledgePointId());
        assertTrue(result.get(0).getDedupKey().endsWith("KNOWLEDGE_POINT:5"));
        verifyNoInteractions(questionRecommendationService);
    }

    @Test
    @DisplayName("高置信度 + 有候选 → 生成题目推荐,并携带题目/难度/建议截止时间")
    void highConfidenceGeneratesQuestionRecommendation() {
        stubMessageAndPoint();
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(
                new KnowledgePointClassification(KP_ID, ConfusionType.CONDITION_CONFUSED.name(),
                        new BigDecimal("0.90"))));
        stubEvents(false);
        Question question = new Question();
        question.setId(31L);
        question.setType("SINGLE_CHOICE");
        question.setDifficulty("EASY");
        when(questionRecommendationService.findCandidates(anyLong(), any(), any(), any(), anyInt()))
                .thenReturn(List.of(new QuestionRecommendationService.Candidate(question,
                        new BigDecimal("0.8800"), "CONDITION_CONFUSED",
                        List.of("条件混淆", "难度匹配"))));

        List<UserRecommendation> result = engine.generateCHAT(USER_ID, MESSAGE_ID, List.of());

        assertEquals(1, result.size());
        UserRecommendation rec = result.get(0);
        assertEquals("QUESTION", rec.getType());
        assertEquals(31L, rec.getQuestionId());
        assertEquals(KP_ID, rec.getKnowledgePointId());
        assertEquals("EASY", rec.getDifficulty());
        assertNotNull(rec.getSuggestedDueAt());
        assertTrue(rec.getReasonTagsJson().contains("条件混淆"));
        assertTrue(rec.getDedupKey().endsWith("QUESTION:31"));
    }

    @Test
    @DisplayName("实时画像触发但题库无候选时，AI 兜底仍保存为 REALTIME_PROFILE")
    void realtimeAiFallbackKeepsRealtimeScene() {
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(KP_ID);
        kp.setName("全概率公式");
        kp.setSubject("数学一");
        Question question = new Question();
        question.setId(77L);
        question.setType("SINGLE_CHOICE");
        question.setDifficulty("MEDIUM");
        AiChatQuestionService.GeneratedSet generated = new AiChatQuestionService.GeneratedSet(
                kp, List.of(new AiChatQuestionService.GeneratedQuestion(question, "条件辨析")));
        when(aiChatQuestionService.generateAndPersist(
                MESSAGE_ID, "全概率公式为什么需要完备事件组？", kp, "数学一", 3))
                .thenReturn(generated);
        RealtimeProfileView profile = new RealtimeProfileView(
                USER_ID, "MATH1", KP_ID,
                new BigDecimal("0.30"), new BigDecimal("0.65"),
                2, 1, new BigDecimal("0.40"), new BigDecimal("0.20"),
                NOW, 7, MESSAGE_ID);

        List<UserRecommendation> result = engine.generateRealtimeWithAi(
                USER_ID, kp, profile, MESSAGE_ID, "全概率公式为什么需要完备事件组？", 3);

        assertEquals(1, result.size());
        UserRecommendation rec = result.get(0);
        assertEquals("REALTIME_PROFILE", rec.getScene());
        assertEquals("KNOWLEDGE_POINT", rec.getContextType());
        assertEquals(KP_ID, rec.getContextId());
        assertEquals("AI_GENERATED_REALTIME", rec.getReasonCode());
        assertTrue(rec.getDedupKey().startsWith("RT_AI:"));
        assertTrue(rec.getReasonTagsJson().contains("AI 动态生成"));
    }

    @Test
    @DisplayName("幂等事件不重复加状态分：created=false 时 apply 只读")
    void doesNotReapplyDuplicateEvents() {
        stubMessageAndPoint();
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(
                new KnowledgePointClassification(KP_ID, ConfusionType.CONCEPT_MISSING.name(),
                        new BigDecimal("0.60"))));
        stubEvents(false);

        engine.generateCHAT(USER_ID, MESSAGE_ID, List.of());

        verify(knowledgeStateService, times(2)).apply(eq(USER_ID), any(), eq(false));
        verify(knowledgeStateService, never()).apply(eq(USER_ID), any(), eq(true));

        ArgumentCaptor<LearningEventCommand> captor = ArgumentCaptor.forClass(LearningEventCommand.class);
        verify(learningEventService, times(2)).record(captor.capture());
        LearningEventCommand asked = captor.getAllValues().get(0);
        LearningEventCommand classified = captor.getAllValues().get(1);
        assertEquals(LearningEventType.QUESTION_ASKED.name(), asked.eventType());
        assertNull(asked.confidence());
        assertEquals(LearningEventType.QUESTION_CLASSIFIED.name(), classified.eventType());
        assertEquals(0, new BigDecimal("0.60").compareTo(classified.confidence()));
    }

    private void stubMessageAndPoint() {
        when(chatService.findMessage(MESSAGE_ID)).thenReturn(message(USER_ID));
        KnowledgePoint kp = new KnowledgePoint();
        kp.setId(KP_ID);
        kp.setName("全概率公式");
        kp.setSubject("数学一");
        when(knowledgePointMapper.selectById(KP_ID)).thenReturn(kp);
    }

    private void stubEvents(boolean created) {
        LearningEvent event = new LearningEvent();
        event.setKnowledgePointId(KP_ID);
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(event, created));
        when(knowledgeStateService.apply(anyLong(), any(), anyBoolean()))
                .thenReturn(new KnowledgeStateView(new BigDecimal("0.20"), new BigDecimal("0.25"), 2, "继续巩固"));
    }

    private ChatMessage message(Long userId) {
        ChatMessage message = new ChatMessage();
        message.setId(MESSAGE_ID);
        message.setUserId(userId);
        message.setRole("user");
        message.setContent("全概率公式为什么要分类?");
        return message;
    }
}
