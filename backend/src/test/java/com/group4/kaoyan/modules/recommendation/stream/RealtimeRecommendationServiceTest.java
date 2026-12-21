package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.learning.event.WrongAnswerRecordedEvent;
import com.group4.kaoyan.modules.recommendation.engine.RecommendationEngine;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.service.RecommendationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RealtimeRecommendationServiceTest {

    private RealtimeProfileRepository repository;
    private KnowledgePointMapper pointMapper;
    private RecommendationEngine engine;
    private RecommendationService recommendationService;
    private RealtimeAiFallbackScheduler aiFallbackScheduler;
    private RealtimeRecommendationService service;
    private ValueOperations<String, String> values;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(RealtimeProfileRepository.class);
        pointMapper = mock(KnowledgePointMapper.class);
        engine = mock(RecommendationEngine.class);
        recommendationService = mock(RecommendationService.class);
        aiFallbackScheduler = mock(RealtimeAiFallbackScheduler.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        service = new RealtimeRecommendationService(
                repository, pointMapper, engine, recommendationService, redis,
                aiFallbackScheduler);
        ReflectionTestUtils.setField(service, "throttleSeconds", 30L);
        ReflectionTestUtils.setField(service, "maxItems", 3);
    }

    @Test
    void highConfusionProfileGeneratesAtMostConfiguredItems() {
        ProfileUpdatedMessage message = message();
        when(values.setIfAbsent(anyString(), eq("profile-1"), any())).thenReturn(true);
        when(repository.load(message)).thenReturn(profile(0.20, 0.65));
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        UserRecommendation rec = new UserRecommendation();
        rec.setId(99L);
        when(engine.generateREALTIME(eq(7L), eq(point), any(), eq(3)))
                .thenReturn(List.of(rec));
        when(recommendationService.saveAndPushRealtime(
                eq(7L), eq(point), any(), eq(200L), eq(List.of(rec))))
                .thenReturn(List.of(rec));

        assertEquals(1, service.recommend(message));
        verify(engine).generateREALTIME(eq(7L), eq(point), any(), eq(3));
    }

    @Test
    void singleQuestionOnlyUpdatesProfileAndDoesNotPushPractice() {
        ProfileUpdatedMessage message = message();
        when(repository.load(message)).thenReturn(profile(0.0, 0.05, 1, 0));

        assertEquals(0, service.recommend(message));
        verifyNoInteractions(engine, recommendationService);
        verify(values, never()).setIfAbsent(anyString(), anyString(), any());
    }

    @Test
    void repeatedQuestionsTriggerPracticeFromProfile() {
        ProfileUpdatedMessage message = message();
        when(values.setIfAbsent(anyString(), eq("profile-1"), any())).thenReturn(true);
        RealtimeProfileView profile = profile(0.0, 0.20, 2, 0);
        when(repository.load(message)).thenReturn(profile);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        UserRecommendation rec = new UserRecommendation();
        rec.setId(100L);
        when(engine.generateREALTIME(7L, point, profile, 3)).thenReturn(List.of(rec));
        when(recommendationService.saveAndPushRealtime(7L, point, profile, 200L, List.of(rec)))
                .thenReturn(List.of(rec));

        assertEquals(1, service.recommend(message));
    }

    @Test
    void triggeredProfileWithoutBankCandidateSchedulesAiFallback() {
        ProfileUpdatedMessage message = message();
        when(values.setIfAbsent(anyString(), eq("profile-1"), any())).thenReturn(true);
        RealtimeProfileView profile = profile(0.0, 0.20, 2, 0);
        when(repository.load(message)).thenReturn(profile);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        when(engine.generateREALTIME(7L, point, profile, 3)).thenReturn(List.of());
        when(aiFallbackScheduler.schedule(7L, point, profile, 200L)).thenReturn(true);

        assertEquals(0, service.recommend(message));
        verify(aiFallbackScheduler).schedule(7L, point, profile, 200L);
        verify(recommendationService, never()).saveAndPushRealtime(
                anyLong(), any(), any(), any(), any());
    }

    @Test
    void thirtySecondThrottlePreventsSecondGeneration() {
        ProfileUpdatedMessage message = message();
        when(values.setIfAbsent(anyString(), eq("profile-1"), any())).thenReturn(false);

        assertEquals(0, service.recommend(message));
        verifyNoInteractions(engine, recommendationService);
    }

    @Test
    void nonTriggerEventDoesNotGenerateRecommendation() {
        ProfileUpdatedMessage message = new ProfileUpdatedMessage(
                "profile-1", 7L, "MATH1", 18L, 1,
                "2026-12-03T10:00:00+08:00", 200L, false);
        assertEquals(0, service.recommend(message));
        verifyNoInteractions(engine, recommendationService);
    }

    @Test
    void committedWrongAnswerImmediatelyUsesBankRecommendation() {
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setSubject("数学一");
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        when(values.setIfAbsent(anyString(), eq("wrong-31"), any())).thenReturn(true);
        UserRecommendation rec = new UserRecommendation();
        rec.setId(101L);
        when(engine.generateREALTIME(eq(7L), eq(point), any(), eq(3)))
                .thenReturn(List.of(rec));
        when(recommendationService.saveAndPushRealtime(
                eq(7L), eq(point), any(), isNull(), eq(List.of(rec))))
                .thenReturn(List.of(rec));

        int count = service.recommendFromWrong(new WrongAnswerRecordedEvent(
                7L, 18L, 31L, LocalDateTime.of(2026, 12, 3, 10, 0)));

        assertEquals(1, count);
        ArgumentCaptor<RealtimeProfileView> profileCaptor =
                ArgumentCaptor.forClass(RealtimeProfileView.class);
        verify(engine).generateREALTIME(eq(7L), eq(point), profileCaptor.capture(), eq(3));
        assertEquals(1, profileCaptor.getValue().wrongCount30m());
        assertEquals(new BigDecimal("0.25"), profileCaptor.getValue().confusionScore());
        assertEquals("MATH1", profileCaptor.getValue().subjectCode());
        verify(aiFallbackScheduler, never()).schedule(anyLong(), any(), any(), any());
    }

    @Test
    void wrongDrivenProfileWithoutBankCandidateNeverGeneratesWithAi() {
        ProfileUpdatedMessage message = message();
        when(values.setIfAbsent(anyString(), eq("profile-1"), any())).thenReturn(true);
        RealtimeProfileView profile = profile(0.0, 0.25, 0, 1);
        when(repository.load(message)).thenReturn(profile);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        when(engine.generateREALTIME(7L, point, profile, 3)).thenReturn(List.of());

        assertEquals(0, service.recommend(message));
        verifyNoInteractions(aiFallbackScheduler);
    }

    private ProfileUpdatedMessage message() {
        return new ProfileUpdatedMessage("profile-1", 7L, "MATH1", 18L, 1,
                "2026-12-03T10:00:00+08:00", 200L, true);
    }

    private RealtimeProfileView profile(double mastery, double confusion) {
        return profile(mastery, confusion, 2, 2);
    }

    private RealtimeProfileView profile(double mastery, double confusion,
                                        int questionCount5m, int wrongCount30m) {
        return new RealtimeProfileView(7L, "MATH1", 18L,
                BigDecimal.valueOf(mastery), BigDecimal.valueOf(confusion),
                questionCount5m, wrongCount30m, new BigDecimal("0.50"), new BigDecimal("0.30"),
                LocalDateTime.of(2026, 12, 3, 10, 0), 1, 200L);
    }
}
