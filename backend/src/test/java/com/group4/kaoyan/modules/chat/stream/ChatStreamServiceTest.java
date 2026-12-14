package com.group4.kaoyan.modules.chat.stream;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.modules.chat.entity.ChatConversation;
import com.group4.kaoyan.modules.chat.entity.ChatMessage;
import com.group4.kaoyan.modules.chat.service.ChatService;
import com.group4.kaoyan.modules.knowledge.service.PromptTemplateLoader;
import com.group4.kaoyan.modules.chat.service.ChatAttachmentService;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskService;
import com.group4.kaoyan.modules.imagequestion.service.QuestionTutorPromptLoader;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeRetrievalPort;
import com.group4.kaoyan.modules.knowledge.service.RetrievalService;
import com.group4.kaoyan.modules.persona.service.PersonaInstructionService;
import com.group4.kaoyan.modules.questionbank.dto.QuestionBankMatch;
import com.group4.kaoyan.modules.questionbank.service.QuestionBankMatchService;
import com.group4.kaoyan.platform.ai.llm.LlmClient;
import com.group4.kaoyan.platform.ai.llm.LlmStreamException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A-1 核心验收：事件顺序与序号连续、无检索结果仍能生成、错误映射、取消清理。
 *
 * <p>不启动 Spring 上下文，也不触碰 SSE —— 本类本来就是给 HTTP 适配器和 MQ 消费者共用的
 * 编排层，能用纯 Flux 单测覆盖。</p>
 */
class ChatStreamServiceTest {

    private ChatService chatService;
    private KnowledgeRetrievalPort retrievalPort;
    private PromptTemplateLoader promptLoader;
    private PersonaInstructionService personaInstructionService;
    private LlmClient llmClient;
    private ChatCancellationRegistry cancellationRegistry;
    private ApplicationEventPublisher eventPublisher;
    private QuestionBankMatchService questionBankMatchService;
    private ChatStreamService service;

    private ChatConversation conversation;
    private ChatMessage userMessage;
    private ChatMessage assistantMessage;

    @BeforeEach
    void setUp() {
        chatService = mock(ChatService.class);
        retrievalPort = mock(KnowledgeRetrievalPort.class);
        promptLoader = mock(PromptTemplateLoader.class);
        personaInstructionService = mock(PersonaInstructionService.class);
        llmClient = mock(LlmClient.class);
        cancellationRegistry = new ChatCancellationRegistry();
        eventPublisher = mock(ApplicationEventPublisher.class);
        questionBankMatchService = mock(QuestionBankMatchService.class);

        AiProperties props = new AiProperties();
        props.getLlm().setModel("deepseek-chat");
        service = new ChatStreamService(chatService, retrievalPort, promptLoader,
                personaInstructionService, mock(ChatAttachmentService.class),
                mock(ImageQuestionTaskService.class), mock(QuestionTutorPromptLoader.class),
                questionBankMatchService,
                llmClient, props, new ObjectMapper(), cancellationRegistry, eventPublisher);

        conversation = new ChatConversation();
        conversation.setId(10L);
        conversation.setUserId(7L);
        conversation.setKbId(3L);

        userMessage = new ChatMessage();
        userMessage.setId(100L);
        assistantMessage = new ChatMessage();
        assistantMessage.setId(200L);

        when(chatService.findOwned(7L, 10L)).thenReturn(conversation);
        when(chatService.recentHistory(10L)).thenReturn("学生：上一题\n助教：选 B\n");
        when(chatService.saveUserMessage(any(), eq(7L), anyString(), any(), anyString())).thenReturn(userMessage);
        when(chatService.saveAssistantMessage(any(), eq(7L), anyString(), anyString(), anyString()))
                .thenReturn(assistantMessage);
        when(promptLoader.render(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("系统提示");
        when(personaInstructionService.instructionFor(anyLong()))
                .thenReturn(PersonaInstructionService.GENTLE_INSTRUCTION);
        when(retrievalPort.buildContext(any())).thenReturn("（未检索到相关片段）");
    }

    private AiRequestContext context(boolean admin) {
        return AiRequestContext.forBackground(7L, 10L, null, admin, Set.of(),
                "req-1", "stream-1", "client-1");
    }

    private List<ChatStreamEvent> collect(AiRequestContext ctx, String question) {
        return service.stream(ctx, question).collectList().block(Duration.ofSeconds(5));
    }

    @Test
    @DisplayName("正常生成：meta→references→delta…→done，sequence 从 1 连续递增")
    void shouldEmitOrderedEventsWithContinuousSequence() {
        when(retrievalPort.retrieve(eq(3L), eq("什么是调剂"), eq(false))).thenReturn(List.of(
                new RetrievalService.Retrieved("2026考研调剂手册.pdf", 11L, 22L, "调剂需要满足国家线", 0.82f)));
        when(llmClient.streamChat(any())).thenReturn(Flux.just("调剂", "要过线"));

        List<ChatStreamEvent> events = collect(context(false), "什么是调剂");

        List<String> types = events.stream().map(ChatStreamEvent::type).collect(Collectors.toList());
        assertEquals(List.of("meta", "references", "delta", "delta", "done"), types);
        for (int i = 0; i < events.size(); i++) {
            assertEquals(i + 1L, events.get(i).sequence(), "sequence 必须从 1 连续");
            assertEquals(1, events.get(i).version());
            assertEquals("req-1", events.get(i).requestId());
            assertEquals("stream-1", events.get(i).streamId());
            assertNotNull(events.get(i).serverTime());
        }
        assertEquals(10L, events.get(0).data().get("conversationId"));
        assertEquals(200L, events.get(events.size() - 1).data().get("messageId"));
        verify(chatService).saveAssistantMessage(any(), eq(7L), eq("调剂要过线"), anyString(), eq("deepseek-chat"));
    }

    @Test
    @DisplayName("普通学生：引用只看脱敏文件名、摘要与相似度，不下发 docId/chunkId")
    @SuppressWarnings("unchecked")
    void shouldDesensitizeReferencesForStudent() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of(
                new RetrievalService.Retrieved("2026考研调剂手册.pdf", 11L, 22L, "调剂需要满足国家线", 0.82f)));
        when(llmClient.streamChat(any())).thenReturn(Flux.just("好"));

        List<ChatStreamEvent> events = collect(context(false), "什么是调剂");
        Map<String, Object> refsEvent = events.stream()
                .filter(e -> "references".equals(e.type())).findFirst().orElseThrow().data();
        List<Map<String, Object>> items = (List<Map<String, Object>>) refsEvent.get("items");

        assertEquals(1, items.size());
        assertEquals("20***.pdf", items.get(0).get("fileName"));
        assertEquals(0.82, (Double) items.get(0).get("score"), 0.001);
        assertFalse(items.get(0).containsKey("docId"));
        assertFalse(items.get(0).containsKey("chunkId"));
        assertFalse(items.get(0).containsKey("docName"));
    }

    @Test
    @DisplayName("管理员：引用保留文档/切片 ID，便于后台核对")
    @SuppressWarnings("unchecked")
    void shouldKeepFullReferencesForAdmin() {
        when(retrievalPort.retrieve(anyLong(), anyString(), eq(true))).thenReturn(List.of(
                new RetrievalService.Retrieved("2026考研调剂手册.pdf", 11L, 22L, "调剂需要满足国家线", 0.82f)));
        when(llmClient.streamChat(any())).thenReturn(Flux.just("好"));

        List<ChatStreamEvent> events = collect(context(true), "什么是调剂");
        List<Map<String, Object>> items = (List<Map<String, Object>>) events.stream()
                .filter(e -> "references".equals(e.type())).findFirst().orElseThrow()
                .data().get("items");

        assertEquals(22L, items.get(0).get("docId"));
        assertEquals(11L, items.get(0).get("chunkId"));
        assertEquals("2026考研调剂手册.pdf", items.get(0).get("docName"));
    }

    @Test
    @DisplayName("检索为空：仍然带着占位上下文完成生成，不中断")
    void shouldStillGenerateWhenRetrievalEmpty() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.just("根据常识…"));

        List<ChatStreamEvent> events = collect(context(false), "没有资料的问题");

        assertEquals(List.of("meta", "references", "delta", "done"),
                events.stream().map(ChatStreamEvent::type).toList());
        verify(promptLoader).render(eq("（未检索到相关片段）"), anyString(), eq("没有资料的问题"),
                eq(PersonaInstructionService.GENTLE_INSTRUCTION));
    }

    @Test
    @DisplayName("题库命中：直接用人工核验的答案，不检索也不调模型")
    void shouldAnswerFromQuestionBankWhenMatched() {
        QuestionBankMatch match = new QuestionBankMatch(9L, "Q_408_OS_032", "CS408",
                "SINGLE_CHOICE", "MEDIUM", "某系统采用 LRU 页面置换算法，访问串为 0,1,2,7,0,5，页框数为 4",
                Map.of("A", "3 次", "B", "5 次", "C", "6 次", "D", "8 次"), "B",
                "LRU 淘汰最久未使用的页，逐个比对后共置换 5 次。", "2019 年 408 统考真题·第 32 题",
                List.of(31L), List.of("KP_408_OS_005"), 0.97);
        when(questionBankMatchService.match(anyString())).thenReturn(java.util.Optional.of(match));

        List<ChatStreamEvent> events = collect(context(false), "LRU 页面置换 页框 4 访问串 0 1 2 7 0 5");

        assertEquals(List.of("meta", "references", "delta", "done"),
                events.stream().map(ChatStreamEvent::type).toList());
        assertEquals("QUESTION_BANK", events.get(0).data().get("answerSource"));
        assertEquals("Q_408_OS_032", events.get(0).data().get("questionCode"));
        assertEquals("question_bank", events.get(3).data().get("finishReason"));

        String content = String.valueOf(events.get(2).data().get("content"));
        assertTrue(content.contains("**答案：**B"));
        assertTrue(content.contains("LRU 淘汰最久未使用的页"));
        assertTrue(content.contains("2019 年 408 统考真题"));

        verify(llmClient, never()).streamChat(any());
        verify(retrievalPort, never()).retrieve(anyLong(), anyString(), anyBoolean());
        verify(chatService).saveAssistantMessage(any(), eq(7L), anyString(), anyString(), eq("question-bank"));
    }

    @Test
    @DisplayName("题库匹配异常：不让答疑失败，回落大模型")
    void shouldFallbackToModelWhenBankMatchFails() {
        when(questionBankMatchService.match(anyString()))
                .thenThrow(new IllegalStateException("题库快照加载失败"));
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.just("模型回答"));

        List<ChatStreamEvent> events = collect(context(false), "什么是调剂");

        assertEquals("AI", events.get(0).data().get("answerSource"));
        assertEquals("done", events.get(events.size() - 1).type());
        verify(chatService).saveAssistantMessage(any(), eq(7L), eq("模型回答"), anyString(), eq("deepseek-chat"));
    }

    @Test
    @DisplayName("模型失败：把上游错误映射成 error 事件，并把已生成片段落库")
    void shouldMapModelErrorToErrorEvent() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.concat(
                Flux.just("半句"),
                Flux.error(new LlmStreamException(LlmStreamException.RATE_LIMITED, "模型限流（HTTP 429）", true))));

        List<ChatStreamEvent> events = collect(context(false), "问题");

        ChatStreamEvent last = events.get(events.size() - 1);
        assertEquals("error", last.type());
        assertEquals("LLM_RATE_LIMITED", last.data().get("code"));
        assertEquals(true, last.data().get("retryable"));
        assertEquals("半句", ((ChatStreamEvent) events.get(events.size() - 2)).data().get("content"));
        verify(chatService).saveAssistantMessage(any(), eq(7L), eq("半句"), anyString(), anyString());
    }

    @Test
    @DisplayName("空问题：只发一个不可重试的 INVALID_REQUEST，不建会话不落库")
    void shouldRejectBlankQuestion() {
        List<ChatStreamEvent> events = collect(context(false), "   ");

        assertEquals(1, events.size());
        assertEquals("error", events.get(0).type());
        assertEquals("INVALID_REQUEST", events.get(0).data().get("code"));
        assertEquals(false, events.get(0).data().get("retryable"));
        verify(chatService, never()).findOwned(anyLong(), anyLong());
        verify(chatService, never()).saveUserMessage(any(), anyLong(), anyString());
    }

    @Test
    @DisplayName("订阅取消：释放模型订阅，且不产生空回答记录")
    void shouldDisposeOnCancel() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.never());

        List<ChatStreamEvent> head = service.stream(context(false), "问题")
                .take(2)
                .collectList()
                .block(Duration.ofSeconds(5));

        assertEquals(List.of("meta", "references"), head.stream().map(ChatStreamEvent::type).toList());
        verify(chatService, never()).saveAssistantMessage(any(), anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("服务端取消：停止生成、保存已生成片段并发出 done(cancelled)")
    void shouldCancelActiveStreamAndEmitCancelledDone() throws Exception {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.never());
        ChatStreamLifecycle lifecycle = mock(ChatStreamLifecycle.class);
        when(lifecycle.persistAssistant(any(), eq(7L), anyString(), anyString(), anyString(),
                eq("stream-1"), eq(ChatMessage.STATUS_CANCELLED), eq("用户主动停止生成"), anyLong()))
                .thenReturn(assistantMessage);

        List<ChatStreamEvent> events = new CopyOnWriteArrayList<>();
        CountDownLatch completed = new CountDownLatch(1);
        service.stream(context(false), "问题", lifecycle).subscribe(event -> {
            events.add(event);
        }, error -> completed.countDown(), completed::countDown);

        waitForEvents(events, 2);
        assertEquals(List.of(ChatStreamEvent.TYPE_META, ChatStreamEvent.TYPE_REFERENCES),
                events.stream().map(ChatStreamEvent::type).toList());
        assertTrue(service.cancel(7L, "stream-1"));
        assertTrue(completed.await(2, TimeUnit.SECONDS));

        ChatStreamEvent done = events.get(events.size() - 1);
        assertEquals(ChatStreamEvent.TYPE_DONE, done.type());
        assertEquals("cancelled", done.data().get("finishReason"));
        assertEquals(200L, done.data().get("messageId"));
        assertEquals(0, done.data().get("partialChars"));
        assertFalse(service.cancel(8L, "stream-1"));
    }

    private void waitForEvents(List<ChatStreamEvent> events, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (events.size() < expected && System.nanoTime() < deadline) {
            Thread.sleep(10L);
        }
    }

    @Test
    @DisplayName("回答完成：发布 ChatAnswerCompletedEvent，携带命中知识点与文档")
    void shouldPublishCompletedEvent() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of(
                new RetrievalService.Retrieved("x.pdf", 11L, 22L, "内容", 0.8f, 42L, 1, null, null)));
        when(llmClient.streamChat(any())).thenReturn(Flux.just("回答"));
        userMessage.setContent("问题");

        collect(context(false), "问题");

        org.mockito.ArgumentCaptor<Object> captor =
                org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher, times(2)).publishEvent(captor.capture());
        assertTrue(captor.getAllValues().stream().anyMatch(value ->
                value instanceof com.group4.kaoyan.modules.learning.dto.ChatQuestionAskedEvent));
        com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent event =
                (com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent)
                        captor.getAllValues().stream()
                                .filter(value -> value instanceof
                                        com.group4.kaoyan.modules.learning.dto.ChatAnswerCompletedEvent)
                                .findFirst()
                                .orElseThrow();
        assertEquals(7L, event.userId());
        assertEquals(10L, event.conversationId());
        assertEquals(200L, event.assistantMessageId());
        assertEquals("问题", event.question());
        assertEquals(List.of(22L), event.referencedDocumentIds());
        assertEquals(List.of(42L), event.referencedKnowledgePointIds());
    }

    @Test
    @DisplayName("模型失败：保留提问行为，但不发布回答完成事件")
    void shouldNotPublishEventOnFailure() {
        when(retrievalPort.retrieve(anyLong(), anyString(), anyBoolean())).thenReturn(List.of());
        when(llmClient.streamChat(any())).thenReturn(Flux.error(
                new LlmStreamException(LlmStreamException.UPSTREAM_ERROR, "失败", false)));

        collect(context(false), "问题");

        org.mockito.ArgumentCaptor<Object> captor =
                org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(eventPublisher).publishEvent(captor.capture());
        assertTrue(captor.getValue()
                instanceof com.group4.kaoyan.modules.learning.dto.ChatQuestionAskedEvent);
    }

    @Test
    @DisplayName("文件名脱敏：保留前两个字与扩展名")
    void shouldMaskFileName() {
        assertEquals("考研***.pdf", ChatStreamService.maskFileName("考研数学真题.pdf"));
        assertEquals("资***", ChatStreamService.maskFileName("资料"));
        assertEquals("A***.docx", ChatStreamService.maskFileName("A.docx"));
        assertEquals("资料", ChatStreamService.maskFileName(null));
        assertTrue(ChatStreamService.maskFileName("考研数学真题.pdf").contains("***"));
    }
}

