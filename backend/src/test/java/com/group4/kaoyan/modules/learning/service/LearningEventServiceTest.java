package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.constant.LearningSourceType;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.event.WrongAnswerRecordedEvent;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("学习事件写入")
class LearningEventServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);
    private static final Long USER_ID = 10001L;
    private static final Long KP_ID = 5L;

    private LearningEventMapper mapper;
    private LearningStreamEventPublisher publisher;
    private ApplicationEventPublisher eventPublisher;
    private LearningEventService service;

    @BeforeEach
    void setUp() {
        mapper = mock(LearningEventMapper.class);
        publisher = mock(LearningStreamEventPublisher.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        service = new LearningEventService(
                mapper, publisher, new ObjectMapper(), clock, eventPublisher);
    }

    @Test
    @DisplayName("缺少幂等键 → 10000")
    void rejectsBlankIdempotencyKey() {
        LearningEventCommand cmd = command(null);
        BizException e = assertThrows(BizException.class, () -> service.record(cmd));
        assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
    }

    @Test
    @DisplayName("幂等键已存在 → 返回原事件且不再插入")
    void returnsExistingEvent() {
        LearningEvent existing = event();
        when(mapper.selectByIdempotencyKey("k1")).thenReturn(existing);

        LearningEventService.RecordResult result = service.record(command("k1"));

        assertFalse(result.created());
        assertSame(existing, result.event());
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("首次写入 → created=true")
    void insertsFirstTime() {
        when(mapper.selectByIdempotencyKey("k1")).thenReturn(null);
        when(mapper.insert(any(LearningEvent.class))).thenReturn(1);

        LearningEventService.RecordResult result = service.record(command("k1"));

        assertTrue(result.created());
        assertEquals("k1", result.event().getIdempotencyKey());
        assertEquals(NOW, result.event().getOccurredAt());
        verify(mapper).insert(any(LearningEvent.class));
        verify(publisher).publish(any(LearningEvent.class), any());
    }

    @Test
    @DisplayName("首次写入答错事件 → 发布事务后即时推荐领域事件")
    void publishesWrongAnswerEvent() {
        when(mapper.selectByIdempotencyKey("wrong-1")).thenReturn(null);
        when(mapper.insert(any(LearningEvent.class))).thenReturn(1);
        LearningEventCommand command = new LearningEventCommand(
                USER_ID, LearningEventType.EXERCISE_WRONG.name(),
                LearningSourceType.ATTEMPT.name(), 88L, null, KP_ID,
                "MEDIUM", null, null, "wrong-1", NOW);

        service.record(command);

        verify(eventPublisher).publishEvent(argThat((Object value) ->
                value instanceof WrongAnswerRecordedEvent event
                        && USER_ID.equals(event.userId())
                        && KP_ID.equals(event.knowledgePointId())
                        && event.attemptId().equals(88L)
                        && NOW.equals(event.occurredAt())));
    }

    @Test
    @DisplayName("并发唯一键冲突 → 回查后 created=false")
    void handlesDuplicateInsert() {
        LearningEvent winner = event();
        when(mapper.selectByIdempotencyKey("k1")).thenReturn(null, winner);
        when(mapper.insert(any(LearningEvent.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate"));

        LearningEventService.RecordResult result = service.record(command("k1"));

        assertFalse(result.created());
        assertSame(winner, result.event());
    }

    private LearningEventCommand command(String key) {
        return new LearningEventCommand(USER_ID, LearningEventType.QUESTION_ASKED.name(),
                LearningSourceType.MESSAGE.name(), 88L, 88L, KP_ID, "UNKNOWN", null, null, key, NOW);
    }

    private LearningEvent event() {
        LearningEvent event = new LearningEvent();
        event.setId(1L);
        event.setUserId(USER_ID);
        event.setKnowledgePointId(KP_ID);
        event.setIdempotencyKey("k1");
        return event;
    }
}
