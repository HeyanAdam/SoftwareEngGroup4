package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.entity.UserKnowledgeState;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import com.group4.kaoyan.modules.learning.mapper.UserKnowledgeStateMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@DisplayName("知识点状态")
class KnowledgeStateServiceTest {

    private static final Long USER_ID = 10001L;
    private static final Long KP_ID = 5L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);

    private UserKnowledgeStateMapper stateMapper;
    private LearningEventMapper eventMapper;
    private KnowledgeStateService service;

    @BeforeEach
    void setUp() {
        stateMapper = mock(UserKnowledgeStateMapper.class);
        eventMapper = mock(LearningEventMapper.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new KnowledgeStateService(stateMapper, eventMapper, clock);
    }

    @Test
    @DisplayName("重复事件(created=false) → 只返回当前状态,绝不重复加分")
    void duplicateEventDoesNotApply() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);

        KnowledgeStateView view = service.apply(USER_ID, event(LearningEventType.QUESTION_ASKED, null, null), false);

        assertNotNull(view);
        assertBig("0.20", view.masteryScore());
        verify(stateMapper, never()).update(any());
    }

    @Test
    @DisplayName("7 天内首次提问 → 困惑 +0.05")
    void firstQuestionAddsFivePercent() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);
        when(eventMapper.countByUserKpTypeSince(anyLong(), anyLong(), anyString(), any())).thenReturn(1);

        service.apply(USER_ID, event(LearningEventType.QUESTION_ASKED, null, null), true);

        assertBig("0.15", state.getShortTermConfusion());
        assertEquals(2, state.getEvidenceCount());
        verify(stateMapper).update(state);
    }

    @Test
    @DisplayName("7 天内重复提问 → 困惑 +0.15,重复计数 +1")
    void repeatedQuestionAddsFifteenPercent() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);
        when(eventMapper.countByUserKpTypeSince(anyLong(), anyLong(), anyString(), any())).thenReturn(2);

        service.apply(USER_ID, event(LearningEventType.QUESTION_ASKED, null, null), true);

        assertBig("0.25", state.getShortTermConfusion());
        assertEquals(1, state.getRepeatedCount7d());
    }

    @Test
    @DisplayName("第二次答错 → 困惑 +0.35,答错计数 +1")
    void secondWrongAnswerAddsMore() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);
        when(eventMapper.countByUserKpTypeSince(anyLong(), anyLong(), anyString(), any())).thenReturn(2);

        service.apply(USER_ID, event(LearningEventType.EXERCISE_WRONG, null, null), true);

        assertBig("0.45", state.getShortTermConfusion());
        assertEquals(1, state.getWrongCount7d());
    }

    @Test
    @DisplayName("答对变式题(value=0.20) → 掌握度 +0.20")
    void correctAnswerRaisesMastery() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);

        service.apply(USER_ID, event(LearningEventType.EXERCISE_CORRECT, null, new BigDecimal("0.20")), true);

        assertBig("0.40", state.getMasteryScore());
    }

    @Test
    @DisplayName("低置信度分类(0.55~0.75) → 只加 0.05 短期困惑,不改掌握度")
    void lowConfidenceOnlyAddsShortTermConfusion() {
        UserKnowledgeState state = state("0.20", "0.10");
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);

        service.apply(USER_ID,
                event(LearningEventType.QUESTION_CLASSIFIED, new BigDecimal("0.60"), null), true);

        assertBig("0.15", state.getShortTermConfusion());
        assertBig("0.20", state.getMasteryScore());
    }

    @Test
    @DisplayName("无状态时创建默认记录")
    void createsStateWhenMissing() {
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(null);
        when(stateMapper.insert(any(UserKnowledgeState.class))).thenReturn(1);
        when(eventMapper.countByUserKpTypeSince(anyLong(), anyLong(), anyString(), any())).thenReturn(1);

        service.apply(USER_ID, event(LearningEventType.QUESTION_ASKED, null, null), true);

        verify(stateMapper).insert(any(UserKnowledgeState.class));
        verify(stateMapper).update(any(UserKnowledgeState.class));
    }

    @Test
    @DisplayName("证据不足不展示薄弱标签")
    void labelRequiresEnoughEvidence() {
        UserKnowledgeState state = state("0.20", "0.10");
        state.setEvidenceCount(1);
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);

        assertNull(service.current(USER_ID, KP_ID).weaknessLabel());

        state.setEvidenceCount(3);
        assertEquals("继续巩固", service.current(USER_ID, KP_ID).weaknessLabel());
    }

    @Test
    @DisplayName("首轮提问(含分类派生事件)不点亮薄弱标签")
    void firstQuestionRoundDoesNotShowWeaknessLabel() {
        UserKnowledgeState state = state("0.00", "0.00");
        state.setEvidenceCount(0);
        when(stateMapper.selectByUserAndKp(USER_ID, KP_ID)).thenReturn(state);
        when(eventMapper.countByUserKpTypeSince(anyLong(), anyLong(), anyString(), any())).thenReturn(1);

        KnowledgeStateView afterAsked = service.apply(USER_ID,
                event(LearningEventType.QUESTION_ASKED, null, null), true);
        assertNull(afterAsked.weaknessLabel());
        assertEquals(1, state.getEvidenceCount());

        KnowledgeStateView afterClassified = service.apply(USER_ID,
                event(LearningEventType.QUESTION_CLASSIFIED, new BigDecimal("0.90"), null), true);
        assertNull(afterClassified.weaknessLabel(), "分类事件只派生，不应让首问即达标签门槛");
        assertEquals(1, state.getEvidenceCount(), "分类事件不应重复计证据");
    }

    private UserKnowledgeState state(String mastery, String confusion) {
        UserKnowledgeState state = new UserKnowledgeState();
        state.setId(1L);
        state.setUserId(USER_ID);
        state.setKnowledgePointId(KP_ID);
        state.setMasteryScore(new BigDecimal(mastery));
        state.setShortTermConfusion(new BigDecimal(confusion));
        state.setEvidenceCount(1);
        state.setQuestionCount7d(0);
        state.setWrongCount7d(0);
        state.setRepeatedCount7d(0);
        state.setLastEventAt(NOW.minusDays(1));
        state.setVersion(0);
        return state;
    }

    private LearningEvent event(LearningEventType type, BigDecimal confidence, BigDecimal value) {
        LearningEvent event = new LearningEvent();
        event.setUserId(USER_ID);
        event.setKnowledgePointId(KP_ID);
        event.setEventType(type.name());
        event.setConfidence(confidence);
        event.setValue(value);
        event.setOccurredAt(NOW);
        return event;
    }

    private void assertBig(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual),
                "expected " + expected + " but was " + actual);
    }
}
