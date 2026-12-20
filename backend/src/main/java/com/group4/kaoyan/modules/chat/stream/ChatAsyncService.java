package com.group4.kaoyan.modules.chat.stream;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.dto.ChatAnswerTaskDTO;
import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatAttachmentService;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskService;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.service.AsyncTaskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 异步问答提交（A-2）：用户消息 + AI_CHAT 任务 + Outbox 同一事务落库，随后立即返回。
 *
 * <p>幂等口径：重复的 {@code (conversationId,userId,clientMessageId)} 只会命中同一条用户消息；
 * 若该消息已有任务，直接复用原 {@code streamId/taskId}，不会再建任务或重复扣模型额度。</p>
 *
 * <p>拍照搜题：{@code imageTaskId} 非空时，用户消息与附件在同一事务里写，
 * 附件写失败则整笔回滚，不会出现“消息发出去了但没有图”。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatAsyncService {

    private final ChatService chatService;
    private final AsyncTaskService asyncTaskService;
    private final ImageQuestionTaskService imageQuestionTaskService;
    private final ChatAttachmentService chatAttachmentService;

    public record ChatSubmission(Long taskId, String streamId, Long conversationId,
                                 Long userMessageId, boolean reused) {
    }

    @Transactional(rollbackFor = Exception.class)
    public ChatSubmission submit(AiRequestContext context, String question) {
        boolean hasImage = context.imageTaskId() != null;
        if (!hasImage && (question == null || question.isBlank())) {
            throw new BizException(400, "问题不能为空");
        }
        if (context.clientMessageId() == null || context.clientMessageId().isBlank()) {
            throw new BizException(400, "clientMessageId 不能为空");
        }

        AsyncTask imageTask = null;
        QuestionVisionClient.Recognition recognition = null;
        if (hasImage) {
            imageTask = imageQuestionTaskService.requireSucceededForChat(context.userId(), context.imageTaskId());
            recognition = imageQuestionTaskService.recognitionOf(imageTask);
            if (recognition == null) {
                throw new BizException(409, "图片识别结果缺失，请重新识别");
            }
        }
        String effectiveQuestion = resolveQuestion(question, recognition);
        String asked = hasImage ? context.askedQuestion() : null;
        String messageContent = ChatQuestionContent.compose(effectiveQuestion, asked);

        ChatConversation conversation = context.conversationId() != null
                ? chatService.findOwned(context.userId(), context.conversationId())
                : chatService.createConversation(context.userId(), context.kbId(),
                hasImage ? ChatQuestionContent.conversationTitle(asked) : effectiveQuestion);

        ChatMessage userMessage = hasImage
                ? chatAttachmentService.saveUserMessageWithAttachment(conversation, context.userId(),
                messageContent, context.clientMessageId(), ChatMessage.STATUS_PENDING,
                imageTask.getId(), imageQuestionTaskService.fileIdOf(imageTask),
                recognition.questionText())
                : chatService.saveUserMessage(conversation, context.userId(),
                messageContent, context.clientMessageId(), ChatMessage.STATUS_PENDING);

        AsyncTask existingTask = asyncTaskService.findChatTask(userMessage.getId());
        if (existingTask != null) {
            String existingStreamId = extractStreamId(existingTask.getPayloadJson());
            log.info("重复 clientMessageId 命中已有任务，直接复用 taskId={} streamId={}",
                    existingTask.getId(), existingStreamId);
            return new ChatSubmission(existingTask.getId(),
                    existingStreamId == null ? context.streamId() : existingStreamId,
                    conversation.getId(), userMessage.getId(), true);
        }

        String streamId = context.streamId() == null || context.streamId().isBlank()
                ? UUID.randomUUID().toString()
                : context.streamId();
        ChatAnswerTaskDTO message = new ChatAnswerTaskDTO();
        message.setUserId(context.userId());
        message.setConversationId(conversation.getId());
        message.setKbId(context.kbId() != null ? context.kbId() : conversation.getKbId());
        message.setQuestion(effectiveQuestion);
        message.setRequestId(context.requestId());
        message.setStreamId(streamId);
        message.setClientMessageId(context.clientMessageId());
        message.setAdminScope(context.isAdmin());
        message.setRoles(context.roles() == null ? Set.of() : Set.copyOf(context.roles()));
        message.setUserMessageId(userMessage.getId());
        message.setImageTaskId(context.imageTaskId());
        message.setAskedQuestion(asked);

        AsyncTask task = asyncTaskService.createAiChatTask(message);
        return new ChatSubmission(task.getId(), streamId, conversation.getId(),
                userMessage.getId(), false);
    }

    /** 用户确认过的题干优先，留空时回落到识别原文。 */
    private static String resolveQuestion(String asked, QuestionVisionClient.Recognition recognition) {
        if (asked != null && !asked.isBlank()) {
            return asked.trim();
        }
        return recognition != null && recognition.questionText() != null
                ? recognition.questionText().trim() : "";
    }

    /** 任务载荷可能是 DTO，也可能是 MyBatis JSON 反序列化后的 Map，这里统一取 streamId。 */
    @SuppressWarnings("unchecked")
    private String extractStreamId(Object payload) {
        if (payload instanceof ChatAnswerTaskDTO dto) {
            return dto.getStreamId();
        }
        if (payload instanceof Map<?, ?> map) {
            Object value = map.get("streamId");
            return value == null ? null : String.valueOf(value);
        }
        return null;
    }
}