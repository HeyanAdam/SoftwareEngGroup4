package com.group4.kaoyan.modules.learning.controller;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.learning.constant.LearningEventType;
import com.group4.kaoyan.modules.learning.dto.KnowledgeStateView;
import com.group4.kaoyan.modules.learning.dto.LearningEventCommand;
import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import com.group4.kaoyan.modules.learning.mapper.LearningEventMapper;
import com.group4.kaoyan.modules.learning.service.KnowledgeStateService;
import com.group4.kaoyan.modules.learning.service.LearningEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("答疑反馈")
class LearningFeedbackControllerTest {

    private static final Long USER_ID = 10001L;
    private static final Long MESSAGE_ID = 200L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 26, 10, 0);

    private ChatService chatService;
    private LearningEventService learningEventService;
    private KnowledgeStateService knowledgeStateService;
    private LearningEventMapper learningEventMapper;
    private LearningFeedbackController controller;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        learningEventService = mock(LearningEventService.class);
        knowledgeStateService = mock(KnowledgeStateService.class);
        learningEventMapper = mock(LearningEventMapper.class);
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.ofHours(8)), ZoneOffset.ofHours(8));
        controller = new LearningFeedbackController(
                chatService, learningEventService, knowledgeStateService, learningEventMapper, clock);
    }

    @Test
    @DisplayName("空 body → 400/10000,不写负反馈")
    void rejectsNullRequest() {
        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::currentUserId).thenReturn(USER_ID);

            BizException e = assertThrows(BizException.class,
                    () -> controller.feedback(MESSAGE_ID, null));

            assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
            verifyNoInteractions(learningEventService);
            verifyNoInteractions(chatService);
        }
    }

    @Test
    @DisplayName("helpful=null → 400/10000,不写负反馈")
    void rejectsNullHelpful() {
        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::currentUserId).thenReturn(USER_ID);

            BizException e = assertThrows(BizException.class, () -> controller.feedback(
                    MESSAGE_ID, new LearningFeedbackController.FeedbackRequest(null)));

            assertEquals(ErrorCode.PARAM_INVALID, e.getCode());
            verifyNoInteractions(learningEventService);
        }
    }

    @Test
    @DisplayName("显式 helpful=false → 写 ANSWER_NOT_HELPFUL")
    void writesNotHelpfulWhenExplicitFalse() {
        ChatMessage message = new ChatMessage();
        message.setId(MESSAGE_ID);
        message.setUserId(USER_ID);
        message.setRole("assistant");
        when(chatService.findMessage(MESSAGE_ID)).thenReturn(message);

        LearningEvent classified = new LearningEvent();
        classified.setKnowledgePointId(5L);
        when(learningEventMapper.selectByIdempotencyKey(
                MESSAGE_ID + ":" + LearningEventType.QUESTION_CLASSIFIED.name())).thenReturn(classified);

        LearningEvent recorded = new LearningEvent();
        recorded.setKnowledgePointId(5L);
        when(learningEventService.record(any()))
                .thenReturn(new LearningEventService.RecordResult(recorded, true));
        when(knowledgeStateService.apply(anyLong(), any(), anyBoolean()))
                .thenReturn(new KnowledgeStateView(
                        new BigDecimal("0.10"), new BigDecimal("0.30"), 2, "继续巩固"));

        try (MockedStatic<SecurityUtils> mocked = mockStatic(SecurityUtils.class)) {
            mocked.when(SecurityUtils::currentUserId).thenReturn(USER_ID);

            controller.feedback(MESSAGE_ID,
                    new LearningFeedbackController.FeedbackRequest(Boolean.FALSE));
        }

        ArgumentCaptor<LearningEventCommand> captor = ArgumentCaptor.forClass(LearningEventCommand.class);
        verify(learningEventService).record(captor.capture());
        assertEquals(LearningEventType.ANSWER_NOT_HELPFUL.name(), captor.getValue().eventType());
    }
}
