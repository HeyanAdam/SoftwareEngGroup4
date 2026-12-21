package com.group4.kaoyan.modules.recommendation.service;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.learning.constant.ConfusionType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import com.group4.kaoyan.modules.question.mapper.QuestionAttemptMapper;
import com.group4.kaoyan.modules.recommendation.mapper.RecommendationMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("题库候选")
class QuestionRecommendationServiceTest {

    private static final Long USER_ID = 10001L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);

    private QuestionMapper questionMapper;
    private QuestionKnowledgePointMapper questionKpMapper;
    private QuestionAttemptMapper attemptMapper;
    private RecommendationMapper recommendationMapper;
    private QuestionRecommendationService service;
    private KnowledgePoint kp;

    @BeforeEach
    void setUp() {
        questionMapper = mock(QuestionMapper.class);
        questionKpMapper = mock(QuestionKnowledgePointMapper.class);
        attemptMapper = mock(QuestionAttemptMapper.class);
        recommendationMapper = mock(RecommendationMapper.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new QuestionRecommendationService(questionMapper, questionKpMapper,
                attemptMapper, recommendationMapper, clock);

        kp = new KnowledgePoint();
        kp.setId(5L);
        kp.setSubject("数学一");
        kp.setName("全概率公式");

        when(questionKpMapper.selectQuestionIdsByKp(5L)).thenReturn(List.of(31L, 32L, 33L));
        when(questionMapper.selectPublishedBySubject("数学一"))
                .thenReturn(List.of(q(31L, "TRUE_FALSE", "EASY"),
                        q(32L, "SINGLE_CHOICE", "MEDIUM"), q(33L, "SINGLE_CHOICE", "EASY")));
        when(recommendationMapper.countRecentByKnowledgePoint(anyLong(), anyLong(), any())).thenReturn(0);
        when(recommendationMapper.selectRecentQuestionIds(anyLong(), any())).thenReturn(Collections.emptyList());
        when(recommendationMapper.selectRecentQuestionIdsByScene(
                anyLong(), anyString(), any())).thenReturn(Collections.emptyList());
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(Collections.emptyList());
    }

    @Test
    @DisplayName("同知识点 24 小时冷却 → 不生成题目")
    void cooldownBlocksCandidates() {
        when(recommendationMapper.countRecentByKnowledgePoint(eq(USER_ID), eq(5L), any())).thenReturn(1);

        assertTrue(service.findCandidates(USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3).isEmpty());
        verify(questionMapper, never()).selectPublishedBySubject(anyString());
    }

    @Test
    @DisplayName("7 天内做过的题被过滤")
    void excludesRecentlyAttempted() {
        QuestionAttempt attempt = new QuestionAttempt();
        attempt.setQuestionId(31L);
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(List.of(attempt));

        List<QuestionRecommendationService.Candidate> candidates =
                service.findCandidates(USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3);

        assertTrue(candidates.stream().noneMatch(c -> c.question().getId().equals(31L)));
    }

    @Test
    @DisplayName("24 小时内推荐过的题被过滤")
    void excludesRecentlyRecommended() {
        when(recommendationMapper.selectRecentQuestionIds(anyLong(), any())).thenReturn(List.of(32L));

        List<QuestionRecommendationService.Candidate> candidates =
                service.findCandidates(USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3);

        assertTrue(candidates.stream().noneMatch(c -> c.question().getId().equals(32L)));
    }

    @Test
    @DisplayName("按权重排序,最多 3 条,判断题优先级最高")
    void sortsByWeightAndLimits() {
        List<QuestionRecommendationService.Candidate> candidates =
                service.findCandidates(USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3);

        assertEquals(3, candidates.size());
        assertEquals(31L, candidates.get(0).question().getId());
        assertTrue(candidates.get(0).score().compareTo(candidates.get(1).score()) >= 0);
    }

    @Test
    @DisplayName("知识点下没有题目 → 空列表,不伪造题目")
    void returnsEmptyWhenNoLinkedQuestions() {
        when(questionKpMapper.selectQuestionIdsByKp(5L)).thenReturn(List.of());

        assertTrue(service.findCandidates(USER_ID, kp, ConfusionType.UNKNOWN, state(), 3).isEmpty());
    }

    @Test
    @DisplayName("实时画像推荐不受知识点整批冷却阻断，但继续使用同场景题目去重")
    void realtimeCandidatesUseSceneSpecificCooldown() {
        service.findRealtimeCandidates(
                USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3);

        verify(recommendationMapper).selectRecentQuestionIdsByScene(
                eq(USER_ID), eq("REALTIME_PROFILE"), any());
        verify(recommendationMapper, never()).countRecentByKnowledgePoint(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("最近答错后直接从题库优先推荐同题型变式题")
    void recentWrongPrioritizesSameQuestionTypeFromBank() {
        QuestionAttempt wrong = new QuestionAttempt();
        wrong.setQuestionId(32L);
        wrong.setCorrect(false);
        wrong.setMastered(false);
        when(attemptMapper.selectRecentByUser(anyLong(), any())).thenReturn(List.of(wrong));

        List<QuestionRecommendationService.Candidate> candidates =
                service.findRealtimeCandidates(
                        USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3, true);

        assertEquals(33L, candidates.get(0).question().getId());
        assertEquals("RECENT_WRONG", candidates.get(0).reasonCode());
        assertTrue(candidates.get(0).reasonTags().contains("错题强化"));
        assertTrue(candidates.get(0).reasonTags().contains("同题型备选"));
        assertTrue(candidates.stream().noneMatch(c -> c.question().getId().equals(32L)));
    }

    @Test
    @DisplayName("AI 污染题即使被错标为数学一也不得进入推荐")
    void excludesContaminatedAiQuestion() {
        Question contaminated = q(34L, "SINGLE_CHOICE", "EASY");
        contaminated.setQuestionCode("Q_AI_65_mx44295k1b3e_3");
        when(questionKpMapper.selectQuestionIdsByKp(5L)).thenReturn(List.of(31L, 32L, 33L, 34L));
        when(questionMapper.selectPublishedBySubject("数学一"))
                .thenReturn(List.of(contaminated, q(31L, "TRUE_FALSE", "EASY"),
                        q(32L, "SINGLE_CHOICE", "MEDIUM"), q(33L, "SINGLE_CHOICE", "EASY")));

        List<QuestionRecommendationService.Candidate> candidates =
                service.findRealtimeCandidates(
                        USER_ID, kp, ConfusionType.CONCEPT_MISSING, state(), 3, true);

        assertTrue(candidates.stream().noneMatch(c -> c.question().getId().equals(34L)));
    }

    private KnowledgeStateView state() {
        return new KnowledgeStateView(new BigDecimal("0.20"), new BigDecimal("0.30"), 1, null);
    }

    private Question q(Long id, String type, String difficulty) {
        Question q = new Question();
        q.setId(id);
        q.setQuestionCode("Q_MATH1_CALC_011_" + String.format("%03d", id));
        q.setSubject("数学一");
        q.setType(type);
        q.setDifficulty(difficulty);
        q.setReviewStatus("APPROVED");
        q.setPublishStatus("PUBLISHED");
        return q;
    }
}
