package com.group4.kaoyan.modules.chat.service;

import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.entity.ChatMessageAttachment;
import com.group4.kaoyan.modules.chat.mapper.ChatAttachmentMapper;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 聊天附件：把图片题与用户消息绑定，并在查历史时补出预览地址。
 *
 * <p>写附件与写用户消息必须在同一个事务里：否则会出现“消息已发出但没有图片”
 * 的半条记录，刷新后用户看到的题目和回答对不上。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatAttachmentService {

    private static final int PREVIEW_EXPIRE_MINUTES = 60;

    private final ChatAttachmentMapper attachmentMapper;
    private final ChatService chatService;
    private final FileService fileService;

    /**
     * 落用户消息 + 写附件（同一事务）。
     *
     * <p>{@code snapshot} 用用户确认后的题干，而不是任务的原始识别结果：
     * 用户改过题目，历史就必须显示改过之后的那份。</p>
     */
    @Transactional(rollbackFor = Exception.class)
    public ChatMessage saveUserMessageWithAttachment(ChatConversation conversation, Long userId,
                                                     String question, String clientMessageId,
                                                     String status, Long imageTaskId, Long fileId,
                                                     String snapshot) {
        ChatMessage message = chatService.saveUserMessage(conversation, userId, question,
                clientMessageId, status);
        attach(message.getId(), userId, fileId, imageTaskId, snapshot);
        return message;
    }

    public void attach(Long messageId, Long userId, Long fileId, Long imageTaskId, String snapshot) {
        if (messageId == null || fileId == null || imageTaskId == null) {
            return;
        }
        ChatMessageAttachment existing = attachmentMapper.selectOne(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<ChatMessageAttachment>lambdaQuery()
                        .eq(ChatMessageAttachment::getMessageId, messageId)
                        .eq(ChatMessageAttachment::getFileId, fileId)
                        .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        ChatMessageAttachment attachment = new ChatMessageAttachment();
        attachment.setMessageId(messageId);
        attachment.setUserId(userId);
        attachment.setFileId(fileId);
        attachment.setImageTaskId(imageTaskId);
        attachment.setAttachmentType(ChatMessageAttachment.TYPE_QUESTION_IMAGE);
        attachment.setRecognizedTextSnapshot(snapshot);
        attachment.setCreateTime(LocalDateTime.now());
        attachmentMapper.insert(attachment);
    }

    /** 查历史时补附件；预览地址每次都重新签发，不落库、不暴露 objectKey。 */
    public void fill(List<ChatMessage> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        List<Long> ids = messages.stream().map(ChatMessage::getId).filter(java.util.Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return;
        }
        List<ChatMessageAttachment> attachments = attachmentMapper.selectList(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<ChatMessageAttachment>lambdaQuery()
                        .in(ChatMessageAttachment::getMessageId, ids));
        if (attachments.isEmpty()) {
            return;
        }
        for (ChatMessage message : messages) {
            List<Map<String, Object>> forMessage = new ArrayList<>();
            for (ChatMessageAttachment attachment : attachments) {
                if (!message.getId().equals(attachment.getMessageId())) {
                    continue;
                }
                forMessage.add(toView(attachment));
            }
            if (!forMessage.isEmpty()) {
                message.setAttachments(forMessage);
            }
        }
    }

    private Map<String, Object> toView(ChatMessageAttachment attachment) {
        String previewUrl = null;
        try {
            previewUrl = fileService.downloadUrl(attachment.getUserId(), attachment.getFileId());
        } catch (Exception e) {
            // 文件被删或存储不可用：历史仍然要能打开，前端显示占位图
            log.warn("生成附件预览地址失败 fileId={}：{}", attachment.getFileId(), e.getMessage());
        }
        // 用 LinkedHashMap：Map.of 不接受 null，存储不可用时 previewUrl 必须允许为空
        Map<String, Object> view = new java.util.LinkedHashMap<>();
        view.put("type", attachment.getAttachmentType());
        view.put("fileId", attachment.getFileId());
        view.put("imageTaskId", attachment.getImageTaskId());
        view.put("previewUrl", previewUrl);
        view.put("expiresInMinutes", PREVIEW_EXPIRE_MINUTES);
        return view;
    }

    public List<ChatMessageAttachment> listByTask(Long imageTaskId) {
        return attachmentMapper.selectList(
                com.baomidou.mybatisplus.core.toolkit.Wrappers.<ChatMessageAttachment>lambdaQuery()
                        .eq(ChatMessageAttachment::getImageTaskId, imageTaskId));
    }

    /** 识别结果里的题干，作为未修改时的默认题干。 */
    public static String snapshotOf(QuestionVisionClient.Recognition recognition) {
        return recognition == null ? null : recognition.questionText();
    }
}