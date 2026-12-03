package com.group4.kaoyan.modules.learning.validator;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.LearningEventBatchRequest;
import com.group4.kaoyan.modules.learning.dto.LearningEventRequest;
import com.group4.kaoyan.modules.recommendation.entity.UserRecommendation;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("客户端学习事件校验")
class ClientLearningEventValidatorTest {

    private static final OffsetDateTime NOW = OffsetDateTime.of(
            2026, 12, 3, 10, 0, 0, 0, ZoneOffset.ofHours(8));
    private KnowledgePointMapper pointMapper;
    private RecommendationMapper recommendationMapper;
    private ClientLearningEventValidator validator;

    @BeforeEach
    void setUp() {
        pointMapper = mock(KnowledgePointMapper.class);
        recommendationMapper = mock(RecommendationMapper.class);
        validator = new ClientLearningEventValidator(
                pointMapper,
                recommendationMapper,
                new ObjectMapper(),
                Clock.fixed(NOW.toInstant(), ZoneOffset.ofHours(8)));
        KnowledgePoint point = new KnowledgePoint();
        point.setId(18L);
        point.setStatus(1);
        when(pointMapper.selectById(18L)).thenReturn(point);
        UserRecommendation recommendation = new UserRecommendation();
        recommendation.setId(55L);
        recommendation.setUserId(7L);
        recommendation.setKnowledgePointId(18L);
        when(recommendationMapper.selectById(55L)).thenReturn(recommendation);
    }

    @Test
    void acceptsWhitelistedRecommendationEventAndDerivesKnowledgePoint() {
        var result = validator.validate(7L, batch(event(
                "RECOMMENDATION_IMPRESSION", "RECOMMENDATION", 55L, null, NOW)));
        assertEquals(1, result.size());
        assertEquals(18L, result.get(0).knowledgePointId());
        assertEquals("RECOMMENDATION", result.get(0).context().resourceType());
    }

    @Test
    void rejectsClientForgedBusinessEvent() {
        BizException error = assertThrows(BizException.class, () -> validator.validate(7L,
                batch(event("EXERCISE_CORRECT", "QUESTION", null, 18L, NOW))));
        assertTrue(error.getMessage().contains("不允许"));
    }

    @Test
    void rejectsFutureTimestampBeyondFiveMinutes() {
        BizException error = assertThrows(BizException.class, () -> validator.validate(7L,
                batch(event("SEARCH_SUBMITTED", null, null, 18L, NOW.plusMinutes(6)))));
        assertTrue(error.getMessage().contains("5 分钟"));
    }

    @Test
    void rejectsAnotherUsersRecommendationResource() {
        BizException error = assertThrows(BizException.class, () -> validator.validate(8L,
                batch(event("RECOMMENDATION_CLICKED", "RECOMMENDATION", 55L, null, NOW))));
        assertEquals(10009, error.getCode());
    }

    private LearningEventBatchRequest batch(LearningEventRequest event) {
        return new LearningEventBatchRequest("session-1", List.of(event));
    }

    private LearningEventRequest event(String type, String resourceType, Long resourceId,
                                       Long pointId, OffsetDateTime occurredAt) {
        return new LearningEventRequest("evt-1", type, occurredAt, "MATH1", pointId,
                resourceType, resourceId, 0L, Map.of("scene", "CHAT"));
    }
}
