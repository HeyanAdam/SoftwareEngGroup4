package com.group4.kaoyan.modules.chat.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatAttachmentService;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskService;
import com.group4.kaoyan.modules.imagequestion.service.QuestionTutorPromptLoader;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeRetrievalPort;
import com.group4.kaoyan.modules.knowledge.service.PromptTemplateLoader;
import com.group4.kaoyan.modules.knowledge.service.RetrievalService;
import com.group4.kaoyan.platform.ai.vision.QuestionVisionClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent;
import com.group4.kaoyan.modules.learning.dto.ChatQuestionAskedEvent;
import com.group4.kaoyan.modules.persona.service.PersonaInstructionService;
import com.group4.kaoyan.modules.questionbank.dto.QuestionBankMatch;
import com.group4.kaoyan.modules.questionbank.service.QuestionBankMatchService;
import com.group4.kaoyan.platform.ai.llm.LlmClient;
import com.group4.kaoyan.platform.ai.llm.LlmStreamException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
//流式生成
/**
 * 流式问答核心：检索 → 组 Prompt → 模型流式生成 → 统一事件流。
 *
 * <p>本类<b>不出现 {@code SseEmitter}</p>：HTTP 适配器负责把事件流翻成旧 SSE 事件名，
 * MQ 消费者负责把事件写入 Redis Stream 并更新数据库。两条链路共用同一份编排逻辑。</p>
 *
 * <p>所有身份/权限信息来自 {@link AiRequestContext}，不读取 {@code StpUtil}，
 * 因此可以在 Tomcat 线程之外（RabbitMQ 监听线程）安全执行。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatStreamService {

    private final ChatService chatService;
    private final KnowledgeRetrievalPort retrievalPort;
    private final PromptTemplateLoader promptTemplateLoader;
    private final PersonaInstructionService personaInstructionService;
    private final ChatAttachmentService chatAttachmentService;
    private final ImageQuestionTaskService imageQuestionTaskService;
    private final QuestionTutorPromptLoader questionTutorPromptLoader;
    private final QuestionBankMatchService questionBankMatchService;
    private final LlmClient llmClient;
    private final AiProperties props;
    private final ObjectMapper objectMapper;
    private final ChatCancellationRegistry cancellationRegistry;
    private final ApplicationEventPublisher eventPublisher;

    public Flux<ChatStreamEvent> stream(AiRequestContext context, String question) {
        return stream(context, question, ChatStreamLifecycle.NOOP);
    }

    /** 带生命周期扩展点的入口：A-2 消费者用它提前建 STREAMING 消息并写 Redis。 */
    public Flux<ChatStreamEvent> stream(AiRequestContext context, String question,
                                        ChatStreamLifecycle lifecycle) {
        ChatStreamLifecycle effective = lifecycle == null ? ChatStreamLifecycle.NOOP : lifecycle;
        return Flux.create(sink -> new Session(context, question, sink, effective).start(),
                FluxSink.OverflowStrategy.BUFFER);
    }

    private final class Session {

        private final AiRequestContext ctx;
        private final String question;
        private final FluxSink<ChatStreamEvent> sink;
        private final ChatStreamLifecycle lifecycle;
        private final AtomicLong sequence = new AtomicLong(0);
        private final AtomicBoolean finished = new AtomicBoolean(false);

        private volatile Disposable subscription;
        private volatile boolean cancelled;
        private volatile ChatCancellationRegistry.Registration cancellationRegistration;
        private final Object emitLock = new Object();

        private ChatConversation conversation;
        private ChatMessage userMessage;
        private List<RetrievalService.Retrieved> hits = List.of();
        private List<Map<String, Object>> references = List.of();
        /** 题库命中时带出的知识点，用于学习画像；走大模型时为空。 */
        private List<Long> bankKpIds = List.of();
        /** 回答来源的模型名：题库直出时为 question-bank，其余为配置的模型名。 */
        private String answerModel;
        private final StringBuilder answer = new StringBuilder();

        private Session(AiRequestContext ctx, String question, FluxSink<ChatStreamEvent> sink,
                        ChatStreamLifecycle lifecycle) {
            this.ctx = ctx;
            this.question = question == null ? null : question.trim();
            this.sink = sink;
            this.lifecycle = lifecycle;
        }

        private void start() {
            cancellationRegistration = cancellationRegistry.register(
                    ctx.userId(), ctx.streamId(), this::finishCancelled);
            sink.onCancel(() -> {
                if (!finished.compareAndSet(false, true)) {
                    closeCancellationRegistration();
                    return;
                }
                cancelled = true;
                Disposable sub = subscription;
                if (sub != null) {
                    sub.dispose();
                }
                // 用户主动断开：已生成的部分仍然落库，避免刷新后回答凭空消失；
                // 一个字都没生成的（仅收到 meta/references）不落空回答。
                if (answer.length() > 0) {
                    persistAssistantIfPossible(null, "FAILED",
                            "客户端断开，仅保存已生成片段");
                }
                closeCancellationRegistration();
            });

            // 图片题的题干可以留空：留空时用识别出的原文，二者都空才算非法请求
            if ((question == null || question.isBlank()) && ctx.imageTaskId() == null) {
                fail(ChatStreamException.invalidRequest("问题不能为空"), 0);
                return;
            }

            //会话 + 6 轮历史 + 存用户消息
            try {
                // 图片题：先确认任务属于本人且已识别成功，再决定题干与 Prompt
                AsyncTask imageTask = null;
                QuestionVisionClient.Recognition recognition = null;
                if (ctx.imageTaskId() != null) {
                    imageTask = imageQuestionTaskService.requireSucceededForChat(ctx.userId(), ctx.imageTaskId());
                    recognition = imageQuestionTaskService.recognitionOf(imageTask);
                    if (recognition == null) {
                        fail(ChatStreamException.invalidRequest("图片识别结果缺失，请重新识别"), 0);
                        return;
                    }
                }
                String effectiveQuestion = resolveQuestion(question, recognition);
                // 学生基于识别结果提出的问题：只在图片题里有意义，普通文字答疑忽略
                String asked = ctx.imageTaskId() == null ? null : ctx.askedQuestion();
                String messageContent = ChatQuestionContent.compose(effectiveQuestion, asked);

                conversation = ctx.conversationId() != null
                        ? chatService.findOwned(ctx.userId(), ctx.conversationId())
                        : chatService.createConversation(ctx.userId(), ctx.kbId(),
                        ctx.imageTaskId() == null
                                ? effectiveQuestion
                                : ChatQuestionContent.conversationTitle(asked));
                Long kbId = ctx.kbId() != null ? ctx.kbId() : conversation.getKbId();
                String history = chatService.recentHistory(conversation.getId());
                // 带图片时消息与附件同一事务落库：附件失败不能留下“已发送但没有图”的消息
                userMessage = imageTask == null
                        ? chatService.saveUserMessage(conversation, ctx.userId(), messageContent,
                        ctx.clientMessageId(), ChatMessage.STATUS_COMPLETED)
                        : chatAttachmentService.saveUserMessageWithAttachment(conversation, ctx.userId(),
                        messageContent, ctx.clientMessageId(), ChatMessage.STATUS_COMPLETED,
                        imageTask.getId(), imageQuestionTaskService.fileIdOf(imageTask),
                        recognition.questionText());
                lifecycle.onStarted(conversation, userMessage, ctx.streamId());
                publishQuestionAskedEvent(conversation, userMessage);

                // 第一跳：先查题库。命中就用人工核验过的题干/答案/解析，
                // 不检索、不调模型；未命中才走后面的 RAG + 大模型。
                // 学生带着具体问题来时不能走题库直出：那等于答整道题，忽略了他问的那一点。
                Optional<QuestionBankMatch> bankMatch = asked == null
                        ? lookupQuestionBank(effectiveQuestion)
                        : Optional.empty();

                emit(ChatStreamEvent.TYPE_META, ChatStreamEvent.payload(
                        "conversationId", conversation.getId(),
                        "userMessageId", userMessage == null ? null : userMessage.getId(),
                        "imageTaskId", ctx.imageTaskId(),
                        "model", bankMatch.isPresent()
                                ? QuestionBankMatchService.MODEL : modelName(),
                        "answerSource", bankMatch.isPresent() ? "QUESTION_BANK" : "AI",
                        "questionCode", bankMatch.map(QuestionBankMatch::questionCode).orElse(null)));

                if (bankMatch.isPresent()) {
                    answerFromQuestionBank(bankMatch.get());
                    return;
                }

                // 普通用户不认 kbId；管理员可指定库。视角来自 context，不再读 StpUtil。
                hits = retrievalPort.retrieve(kbId, effectiveQuestion, ctx.isAdmin());
                references = toReferences(hits, ctx.isAdmin());
                emit(ChatStreamEvent.TYPE_REFERENCES, ChatStreamEvent.payload("items", references));

                // 模式只进系统提示，不塞进用户问题文本，避免污染历史与后续检索
                String personaInstruction = personaInstructionService.instructionFor(ctx.userId());
                String context = retrievalPort.buildContext(hits);
                String prompt = recognition == null
                        ? promptTemplateLoader.render(context, history, effectiveQuestion, personaInstruction)
                        : questionTutorPromptLoader.render(context, history, effectiveQuestion,
                        personaInstruction, recognition.questionText(), recognition.confidence(), asked);
                List<LlmClient.Msg> messages = List.of(
                        LlmClient.Msg.system(prompt), LlmClient.Msg.user(messageContent));

                subscription = llmClient.streamChat(messages).subscribe(
                        this::onDelta,
                        this::onError,
                        this::onComplete);
            } catch (Exception e) {
                fail(e, 0);
            }
        }

        /**
         * 题库匹配失败不能拖垮答疑：查库异常、快照加载失败都按「未命中」处理，
         * 后续照常检索 + 调模型。
         */
        private Optional<QuestionBankMatch> lookupQuestionBank(String question) {
            try {
                return questionBankMatchService.match(question);
            } catch (Exception e) {
                log.warn("题库匹配异常，回落大模型：{}", e.getMessage());
                return Optional.empty();
            }
        }

        /**
         * 命中题库：把人工核验的答案直接作为最终回答下发。
         *
         * <p>事件顺序与走模型时一致（meta → references → delta → done），
         * 前端不需要区分两条链路；meta 里的 {@code answerSource} 与 done 里的
         * {@code finishReason=question_bank} 用于打「题库直出」标记。</p>
         */
        private void answerFromQuestionBank(QuestionBankMatch match) {
            bankKpIds = match.knowledgePointIds() == null ? List.of() : match.knowledgePointIds();
            answerModel = QuestionBankMatchService.MODEL;
            references = List.of(bankReference(match));
            emit(ChatStreamEvent.TYPE_REFERENCES, ChatStreamEvent.payload("items", references));

            String content = composeBankAnswer(match);
            answer.append(content);
            emit(ChatStreamEvent.TYPE_DELTA, ChatStreamEvent.payload("content", content));

            if (!finished.compareAndSet(false, true)) {
                return;
            }
            closeCancellationRegistration();
            ChatMessage saved = persistAssistantIfPossible(null, "COMPLETED", null);
            publishCompletedEvent(saved);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("messageId", saved == null ? null : saved.getId());
            data.put("model", QuestionBankMatchService.MODEL);
            data.put("promptTokens", 0);
            data.put("completionTokens", 0);
            data.put("finishReason", "question_bank");
            data.put("answerSource", "QUESTION_BANK");
            data.put("questionCode", match.questionCode());
            emit(ChatStreamEvent.TYPE_DONE, data);
            sink.complete();
        }

        /** 题库命中也要给前端一条「引用」，样式与资料引用一致，只是 type 标成 QUESTION_BANK。 */
        private Map<String, Object> bankReference(QuestionBankMatch match) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("index", 1);
            item.put("type", "QUESTION_BANK");
            item.put("questionCode", match.questionCode());
            item.put("fileName", match.sourceName() == null || match.sourceName().isBlank()
                    ? "题库" : match.sourceName());
            item.put("score", Math.round(match.score() * 100) / 100.0);
            item.put("summary", "题库命中：" + match.questionCode());
            return item;
        }

        /** 把题库里的结构化字段拼成学生可读的 Markdown 回答。 */
        private String composeBankAnswer(QuestionBankMatch match) {
            StringBuilder sb = new StringBuilder();
            if (match.options() != null && !match.options().isEmpty()) {
                sb.append("**选项**\n\n");
                match.options().forEach((key, text) ->
                        sb.append(key).append(". ").append(text).append('\n'));
                sb.append('\n');
            }
            sb.append("**答案：**").append(match.answer()).append("\n\n");
            sb.append("**解析**\n\n").append(match.explanation()).append("\n\n");
            sb.append("**来源：**").append(match.sourceName() == null || match.sourceName().isBlank()
                    ? "题库（人工复核）" : match.sourceName()).append('\n');
            sb.append("题库直出，题目与解析均经人工复核。\n\n");
            sb.append("> 需要更细的讲解可以继续追问，助教会接着展开。");
            return sb.toString();
        }

        /** 落库时记录真实来源：题库直出记 question-bank，模型生成记配置的模型名。 */
        private String effectiveModel() {
            return answerModel == null || answerModel.isBlank()
                    ? modelName() : answerModel;
        }

        /** 兜底切换后要如实告诉前端实际用的是哪个模型。 */
        private String modelName() {
            String actual = llmClient.modelName();
            return actual == null || actual.isBlank() ? props.getLlm().getModel() : actual;
        }

        private void onDelta(String delta) {
            if (cancelled || delta == null || delta.isEmpty()) {
                return;
            }
            answer.append(delta);
            emit(ChatStreamEvent.TYPE_DELTA, ChatStreamEvent.payload("content", delta));
        }

        private void onError(Throwable error) {
            fail(error, answer.length());
        }

        private void onComplete() {
            if (cancelled || !finished.compareAndSet(false, true)) {
                return;
            }
            closeCancellationRegistration();
            ChatMessage saved = persistAssistantIfPossible(null, "COMPLETED", null);
            publishCompletedEvent(saved);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("messageId", saved == null ? null : saved.getId());
            data.put("model", modelName());
            data.put("promptTokens", 0);
            data.put("completionTokens", 0);
            data.put("finishReason", "stop");
            emit(ChatStreamEvent.TYPE_DONE, data);
            sink.complete();
        }

        private void fail(Throwable error, int emittedChars) {
            if (cancelled || !finished.compareAndSet(false, true)) {
                return;
            }
            closeCancellationRegistration();
            ChatMessage saved = persistAssistantIfPossible(error, "FAILED", safeMessage(error));
            String code = errorCodeOf(error);
            boolean retryable = error instanceof LlmStreamException llm && llm.isRetryable();
            String message = safeMessage(error);
            log.warn("流式问答失败：code={} retryable={} message={}", code, retryable, message);

            Map<String, Object> data = new LinkedHashMap<>();
            data.put("code", code);
            data.put("message", message);
            data.put("retryable", retryable);
            data.put("messageId", saved == null ? null : saved.getId());
            data.put("partialChars", emittedChars);
            emit(ChatStreamEvent.TYPE_ERROR, data);
            sink.complete();
        }

        private void finishCancelled() {
            if (!finished.compareAndSet(false, true)) {
                closeCancellationRegistration();
                return;
            }
            synchronized (emitLock) {
                cancelled = true;
                Disposable sub = subscription;
                if (sub != null) {
                    sub.dispose();
                }
                ChatMessage saved = persistAssistantIfPossible(null,
                        ChatMessage.STATUS_CANCELLED, "用户主动停止生成");
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("messageId", saved == null ? null : saved.getId());
                data.put("model", modelName());
                data.put("finishReason", "cancelled");
                data.put("partialChars", answer.length());
                ChatStreamEvent event = ChatStreamEvent.of(
                        ChatStreamEvent.TYPE_DONE,
                        ctx.requestId(),
                        ctx.streamId(),
                        sequence.incrementAndGet(),
                        data);
                sink.next(event);
                try {
                    lifecycle.onEvent(event);
                } catch (Exception e) {
                    log.warn("取消事件旁路处理失败 streamId={}：{}", ctx.streamId(), e.getMessage());
                }
                sink.complete();
            }
            closeCancellationRegistration();
        }

        private ChatMessage persistAssistantIfPossible(Throwable error, String status, String errorMessage) {
            if (conversation == null) {
                return null;
            }
            try {
                String referencesJson = toJson(references);
                ChatMessage fromLifecycle = lifecycle.persistAssistant(conversation, ctx.userId(),
                        answer.toString(), referencesJson, effectiveModel(),
                        ctx.streamId(), status, errorMessage, sequence.get());
                if (fromLifecycle != null) {
                    return fromLifecycle;
                }
                return chatService.saveAssistantMessage(conversation, ctx.userId(),
                        answer.toString(), referencesJson, effectiveModel());
            } catch (Exception saveError) {
                log.warn("保存回答失败（不影响流关闭）：{}", saveError.getMessage());
                return null;
            }
        }

        /**
         * 回答完成事件。发布失败只记 WARN，不影响 done 事件与流关闭。
         * 失败/取消链路不调用本方法。
         */
        private void publishCompletedEvent(ChatMessage saved) {
            if (saved == null || conversation == null || userMessage == null) {
                return;
            }
            try {
                List<Long> docIds = hits.stream()
                        .map(RetrievalService.Retrieved::docId)
                        .filter(id -> id > 0)
                        .distinct()
                        .toList();
                List<Long> kpIds = new ArrayList<>(hits.stream()
                        .map(RetrievalService.Retrieved::knowledgePointId)
                        .filter(id -> id > 0)
                        .toList());
                // 题库命中时没有检索片段，知识点来自题目的关联关系
                bankKpIds.stream().filter(id -> id != null && id > 0).forEach(kpIds::add);
                List<Long> distinctKpIds = kpIds.stream().distinct().toList();
                eventPublisher.publishEvent(new ChatAnswerCompletedEvent(
                        ctx.userId(), conversation.getId(), userMessage.getId(), saved.getId(),
                        userMessage.getContent(), saved.getContent(), docIds, distinctKpIds));
            } catch (Exception e) {
                log.warn("发布答疑完成事件失败，忽略 assistantMessageId={} err={}",
                        saved.getId(), e.getMessage());
            }
        }

        /**
         * 用户问题一旦落库就进入学习行为流。Embedding、检索或回答失败都不能抹掉提问事实。
         */
        private void publishQuestionAskedEvent(ChatConversation conversation, ChatMessage userMessage) {
            if (conversation == null || userMessage == null || userMessage.getId() == null) {
                return;
            }
            try {
                eventPublisher.publishEvent(new ChatQuestionAskedEvent(
                        ctx.userId(), conversation.getId(), userMessage.getId(), userMessage.getContent()));
            } catch (Exception e) {
                log.warn("发布用户提问行为事件失败，忽略 userMessageId={} err={}",
                        userMessage.getId(), e.getMessage());
            }
        }

        private void emit(String type, Map<String, Object> data) {
            synchronized (emitLock) {
                if (cancelled) {
                    return;
                }
                ChatStreamEvent event = ChatStreamEvent.of(type, ctx.requestId(), ctx.streamId(),
                        sequence.incrementAndGet(), data);
                sink.next(event);
                try {
                    lifecycle.onEvent(event);
                } catch (Exception e) {
                    log.warn("流式事件旁路处理失败（不影响主流程）：{}", e.getMessage());
                }
            }
        }

        private void closeCancellationRegistration() {
            ChatCancellationRegistry.Registration registration = cancellationRegistration;
            if (registration != null) {
                registration.close();
                cancellationRegistration = null;
            }
        }
    }

    /** 取消指定用户的活跃流；流不存在、已结束或不属于该用户时返回 false。 */
    public boolean cancel(Long userId, String streamId) {
        return cancellationRegistry.cancel(userId, streamId);
    }

    /** 管理员可见文档 id / 切片 id；普通学生只拿脱敏文件名、摘要与相似度。 */
    List<Map<String, Object>> toReferences(List<RetrievalService.Retrieved> hits, boolean admin) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (hits == null) {
            return list;
        }
        for (int i = 0; i < hits.size(); i++) {
            RetrievalService.Retrieved r = hits.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("index", i + 1);
            if (admin) {
                m.put("docName", r.docName());
                m.put("docId", r.docId());
                m.put("chunkId", r.chunkId());
                m.put("score", r.score());
                m.put("snippet", snippet(r.content(), 120));
            } else {
                m.put("fileName", maskFileName(r.docName()));
                m.put("score", Math.round(r.score() * 100) / 100.0);
                m.put("summary", snippet(r.content(), 80));
            }
            list.add(m);
        }
        return list;
    }

    /**
     * 用户确认过的题干优先；留空时回落到识别出的原文。
     * 二者都空说明前端没把题目传上来，返回空串交由 Prompt 层提示学生确认题目。
     */
    private static String resolveQuestion(String asked, QuestionVisionClient.Recognition recognition) {
        if (asked != null && !asked.isBlank()) {
            return asked.trim();
        }
        if (recognition != null && recognition.questionText() != null) {
            return recognition.questionText().trim();
        }
        return "";
    }

    static String maskFileName(String name) {
        if (name == null || name.isBlank()) {
            return "资料";
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        String visible = base.length() <= 2 ? base.substring(0, 1) : base.substring(0, 2);
        return visible + "***" + ext;
    }

    private static String snippet(String content, int max) {
        if (content == null) {
            return "";
        }
        return content.length() > max ? content.substring(0, max) : content;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }

    static String errorCodeOf(Throwable error) {
        if (error instanceof ChatStreamException cse) {
            return cse.getCode();
        }
        if (error instanceof LlmStreamException llm) {
            return llm.getCode();
        }
        if (error instanceof BizException biz) {
            int code = biz.getCode();
            if (code == 404) {
                return "CONVERSATION_NOT_FOUND";
            }
            if (code == com.group4.kaoyan.common.ErrorCode.NO_DATA_ACCESS || code == 403) {
                return "FORBIDDEN";
            }
            if (code == 429) {
                return "RATE_LIMITED";
            }
            if (code >= 400 && code < 500) {
                return "INVALID_REQUEST";
            }
        }
        Throwable cause = error.getCause();
        if (cause != null && cause != error) {
            return errorCodeOf(cause);
        }
        return "INTERNAL_ERROR";
    }

    static String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            return "生成失败";
        }
        return message.length() > 300 ? message.substring(0, 300) : message;
    }
}
