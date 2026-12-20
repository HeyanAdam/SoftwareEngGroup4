package com.group4.kaoyan.modules.chat.service;

import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.common.security.DataScopeService;
import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.mapper.ConversationMapper;
import com.group4.kaoyan.modules.chat.mapper.MessageMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 用户消息落库：带 clientMessageId 时按调用方给的状态落库，重复提交不产生第二条。 */
class ChatServiceTest {

    private MessageMapper messageMapper;
    private ChatService service;
    private ChatConversation conversation;

    @BeforeEach
    void setUp() {
        messageMapper = mock(MessageMapper.class);
        service = new ChatService(mock(ConversationMapper.class), messageMapper,
                new AiProperties(), mock(DataScopeService.class));
        conversation = new ChatConversation();
        conversation.setId(3L);
        when(messageMapper.selectList(any())).thenReturn(List.of());
    }

    @Test
    void shouldSaveSynchronousUserMessageAsCompleted() {
        service.saveUserMessage(conversation, 1L, "题干", "cid-1", ChatMessage.STATUS_COMPLETED);

        ChatMessage saved = captureInserted();
        assertEquals(ChatMessage.STATUS_COMPLETED, saved.getStatus());
        assertNotNull(saved.getCompletedAt());
    }

    @Test
    void shouldKeepPendingForAsyncUserMessage() {
        service.saveUserMessage(conversation, 1L, "题干", "cid-1", ChatMessage.STATUS_PENDING);

        ChatMessage saved = captureInserted();
        assertEquals(ChatMessage.STATUS_PENDING, saved.getStatus());
        assertNull(saved.getCompletedAt());
    }

    @Test
    void shouldReuseExistingMessageForSameClientMessageId() {
        ChatMessage existing = new ChatMessage();
        existing.setId(77L);
        when(messageMapper.selectList(any())).thenReturn(List.of(existing));

        ChatMessage result = service.saveUserMessage(conversation, 1L, "题干", "cid-1",
                ChatMessage.STATUS_COMPLETED);

        assertEquals(77L, result.getId());
        verify(messageMapper, never()).insert(any(ChatMessage.class));
    }

    private ChatMessage captureInserted() {
        ArgumentCaptor<ChatMessage> captor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messageMapper).insert(captor.capture());
        return captor.getValue();
    }
}
