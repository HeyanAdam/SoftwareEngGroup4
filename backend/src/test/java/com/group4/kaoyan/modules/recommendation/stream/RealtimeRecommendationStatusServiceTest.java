package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import com.group4.kaoyan.modules.recommendation.dto.RealtimeRecommendationStatusVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RealtimeRecommendationStatusServiceTest {

    private static final Long USER_ID = 7L;
    private static final Long KP_ID = 18L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 15, 10, 0);

    private RealtimeProfileRepository repository;
    private RealtimeAiCoordinator coordinator;
    private KnowledgePointMapper pointMapper;
    private RealtimeRecommendationStatusService service;

    @BeforeEach
    void setUp() {
        repository = mock(RealtimeProfileRepository.class);
        coordinator = mock(RealtimeAiCoordinator.class);
        pointMapper = mock(KnowledgePointMapper.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new RealtimeRecommendationStatusService(
                repository, coordinator, pointMapper, clock);
        KnowledgePoint point = new KnowledgePoint();
        point.setId(KP_ID);
        point.setCode("KP_MATH1_PROB_001");
        point.setName("全概率公式");
        when(pointMapper.selectById(KP_ID)).thenReturn(point);
    }

    @Test
    void noProfileIsExplicitlyReported() {
        when(repository.loadLatest(USER_ID)).thenReturn(null);

        RealtimeRecommendationStatusVO status = service.buildStatus(USER_ID, false);

        assertEquals(RealtimeRecommendationStatusService.NO_PROFILE, status.state());
        assertNull(status.knowledgePoint());
    }

    @Test
    void oldProfileIsStaleInsteadOfClaimingUserNeedsNothing() {
        when(repository.loadLatest(USER_ID)).thenReturn(profile(NOW.minusDays(3), 0.2, 2, 0));

        RealtimeRecommendationStatusVO status = service.buildStatus(USER_ID, false);

        assertEquals(RealtimeRecommendationStatusService.STALE, status.state());
        assertFalse(status.profileFresh());
        assertEquals("全概率公式", status.knowledgePoint().name());
    }

    @Test
    void freshProfileExposesTriggerProgressWhileWaiting() {
        when(repository.loadLatest(USER_ID)).thenReturn(profile(NOW.minusMinutes(2), 0.2, 1, 0));

        RealtimeRecommendationStatusVO status = service.buildStatus(USER_ID, false);

        assertEquals(RealtimeRecommendationStatusService.WAITING, status.state());
        assertTrue(status.profileFresh());
        assertFalse(status.triggerReady());
        assertEquals(1, status.questionCount5m());
        assertEquals(2, status.triggerProgress().questionCount5mTarget());
    }

    @Test
    void highNeedWithoutCandidatesShowsAiGeneratingWhenWorkerIsActive() {
        RealtimeProfileView profile = profile(NOW.minusMinutes(1), 0.2, 2, 0);
        when(repository.loadLatest(USER_ID)).thenReturn(profile);
        when(coordinator.isGenerating(USER_ID, KP_ID)).thenReturn(true);

        RealtimeRecommendationStatusVO status = service.buildStatus(USER_ID, false);

        assertEquals(RealtimeRecommendationStatusService.GENERATING, status.state());
        assertTrue(status.triggerReady());
    }

    @Test
    void highNeedWithoutCandidatesOrWorkerExplainsNoCandidate() {
        when(repository.loadLatest(USER_ID)).thenReturn(profile(NOW.minusMinutes(1), 0.2, 2, 0));
        when(coordinator.isGenerating(USER_ID, KP_ID)).thenReturn(false);

        assertEquals(RealtimeRecommendationStatusService.NO_CANDIDATE,
                service.buildStatus(USER_ID, false).state());
    }

    @Test
    void nonEmptyPoolAlwaysShowsReady() {
        when(repository.loadLatest(USER_ID)).thenReturn(null);

        assertEquals(RealtimeRecommendationStatusService.READY,
                service.buildStatus(USER_ID, true).state());
    }

    private static RealtimeProfileView profile(LocalDateTime activeAt, double confusion,
                                                int questions, int wrong) {
        return new RealtimeProfileView(
                USER_ID, "MATH1", KP_ID,
                new BigDecimal("0.30"), BigDecimal.valueOf(confusion),
                questions, wrong, new BigDecimal("0.60"), new BigDecimal("0.20"),
                activeAt, 8, 200L);
    }
}
