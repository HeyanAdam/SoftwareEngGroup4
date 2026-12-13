package com.group4.kaoyan.modules.chat.service;

import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.entity.ChatMessageAttachment;
import com.group4.kaoyan.modules.chat.mapper.ChatAttachmentMapper;
import com.group4.kaoyan.modules.file.service.FileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 聊天附件：与用户消息同事务写入，重复提交不产生第二条。 */
class ChatAttachmentServiceTest {

    private ChatAttachmentMapper attachmentMapper;
    private ChatService chatService;
    private FileService fileService;
    private ChatAttachmentService service;

    @BeforeEach
    void setUp() {
        attachmentMapper = mock(ChatAttachmentMapper.class);
        chatService = mock(ChatService.class);
        fileService = mock(FileService.class);
        service = new ChatAttachmentService(attachmentMapper, chatService, fileService);
    }

    @Test
    void shouldSaveMessageAndAttachmentTogether() {
        ChatConversation conversation = new ChatConversation();
        conversation.setId(3L);
        ChatMessage saved = new ChatMessage();
        saved.setId(77L);
        when(chatService.saveUserMessage(any(), anyLong(), anyString(), anyString(), anyString()))
                .thenReturn(saved);
        when(attachmentMapper.selectOne(any())).thenReturn(null);

        ChatMessage result = service.saveUserMessageWithAttachment(conversation, 1L,
                "求单调区间", "cid-1", ChatMessage.STATUS_COMPLETED, 501L, 101L, "已知 f(x)=x^2");

        assertEquals(77L, result.getId());
        ArgumentCaptor<ChatMessageAttachment> captor = ArgumentCaptor.forClass(ChatMessageAttachment.class);
        verify(attachmentMapper).insert(captor.capture());
        ChatMessageAttachment attachment = captor.getValue();
        assertEquals(77L, attachment.getMessageId());
        assertEquals(101L, attachment.getFileId());
        assertEquals(501L, attachment.getImageTaskId());
        assertEquals(ChatMessageAttachment.TYPE_QUESTION_IMAGE, attachment.getAttachmentType());
        assertEquals("已知 f(x)=x^2", attachment.getRecognizedTextSnapshot());
    }

    @Test
    void shouldNotDuplicateAttachment() {
        when(attachmentMapper.selectOne(any())).thenReturn(new ChatMessageAttachment());
        service.attach(77L, 1L, 101L, 501L, "快照");
        verify(attachmentMapper, never()).insert(any(ChatMessageAttachment.class));
    }

    @Test
    void shouldFillPreviewUrlForHistory() {
        ChatMessage message = new ChatMessage();
        message.setId(77L);
        ChatMessageAttachment attachment = new ChatMessageAttachment();
        attachment.setId(1L);
        attachment.setMessageId(77L);
        attachment.setUserId(1L);
        attachment.setFileId(101L);
        attachment.setImageTaskId(501L);
        attachment.setAttachmentType(ChatMessageAttachment.TYPE_QUESTION_IMAGE);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(attachment));
        when(fileService.downloadUrl(1L, 101L)).thenReturn("https://minio/preview");

        service.fill(List.of(message));

        assertEquals(1, message.getAttachments().size());
        assertEquals("https://minio/preview", message.getAttachments().get(0).get("previewUrl"));
        assertEquals(101L, message.getAttachments().get(0).get("fileId"));
    }

    @Test
    void shouldKeepHistoryWhenPreviewFails() {
        ChatMessage message = new ChatMessage();
        message.setId(77L);
        ChatMessageAttachment attachment = new ChatMessageAttachment();
        attachment.setMessageId(77L);
        attachment.setUserId(1L);
        attachment.setFileId(101L);
        attachment.setImageTaskId(501L);
        attachment.setAttachmentType(ChatMessageAttachment.TYPE_QUESTION_IMAGE);
        when(attachmentMapper.selectList(any())).thenReturn(List.of(attachment));
        when(fileService.downloadUrl(1L, 101L)).thenThrow(new RuntimeException("minio down"));

        service.fill(List.of(message));

        assertEquals(1, message.getAttachments().size());
        assertTrue(message.getAttachments().get(0).get("previewUrl") == null);
    }

    private static Long anyLong() {
        return org.mockito.ArgumentMatchers.anyLong();
    }
}