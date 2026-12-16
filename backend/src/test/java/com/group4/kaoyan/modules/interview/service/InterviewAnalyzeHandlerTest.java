package com.group4.kaoyan.modules.interview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.entity.InterviewReport;
import com.group4.kaoyan.modules.interview.entity.InterviewSession;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewReportMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewSessionMapper;
import com.group4.kaoyan.platform.ai.llm.LlmClient;
import com.group4.kaoyan.platform.ai.transcribe.LocalTranscribeClient;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 分析 Handler：重复消费不再调模型、转写为空不可重试失败、
 * LLM 非法 JSON 重试后降级（绝不 500）、分数 clamp 0~100、建议截断 3 条、
 * 报告走 INSERT IGNORE（uk_report_session 兜底）。
 */
class InterviewAnalyzeHandlerTest {

    private AsyncTaskMapper asyncTaskMapper;
    private InterviewSessionMapper sessionMapper;
    private InterviewQuestionMapper questionMapper;
    private InterviewReportMapper reportMapper;
    private InterviewSessionService sessionService;
    private FileService fileService;
    private StorageService storageService;
    private LocalTranscribeClient transcribeClient;
    private LlmClient llmClient;
    private InterviewAnalyzeHandler handler;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        asyncTaskMapper = mock(AsyncTaskMapper.class);
        sessionMapper = mock(InterviewSessionMapper.class);
        questionMapper = mock(InterviewQuestionMapper.class);
        reportMapper = mock(InterviewReportMapper.class);
        sessionService = mock(InterviewSessionService.class);
        fileService = mock(FileService.class);
        storageService = mock(StorageService.class);
        transcribeClient = mock(LocalTranscribeClient.class);
        llmClient = mock(LlmClient.class);
        handler = new InterviewAnalyzeHandler(asyncTaskMapper, sessionMapper, questionMapper,
                reportMapper, sessionService, fileService, storageService,
                transcribeClient, llmClient, objectMapper);
    }

    private AsyncTask task() {
        AsyncTask task = new AsyncTask();
        task.setId(501L);
        task.setTaskType(InterviewSessionService.TASK_TYPE);
        task.setStatus(AsyncTask.STATUS_PENDING);
        task.setUserId(1L);
        return task;
    }

    private void stubHappyPath(String transcript) {
        when(asyncTaskMapper.selectById(501L)).thenReturn(task());
        when(asyncTaskMapper.markRunning(501L, 10)).thenReturn(1);
        when(sessionService.payloadMap(any(AsyncTask.class))).thenReturn(Map.of(
                "sessionId", 9L,
                "fileId", 101L,
                "objectKey", "interview/1/2026/12/a.webm",
                "bucketName", "kaoyan",
                "contentType", "video/webm"));
        InterviewSession session = new InterviewSession();
        session.setId(9L);
        session.setUserId(1L);
        session.setQuestionId(1L);
        session.setStatus(InterviewSession.STATUS_ANALYZING);
        when(sessionMapper.selectById(9L)).thenReturn(session);
        when(reportMapper.selectBySessionId(9L)).thenReturn(null);
        InterviewQuestion question = new InterviewQuestion();
        question.setId(1L);
        question.setSubject("综合");
        question.setCategory("自我介绍");
        question.setContent("请用一分钟做中文自我介绍。");
        question.setReferencePoints("评分参考要点");
        when(questionMapper.selectById(1L)).thenReturn(question);
        FileObject file = new FileObject();
        file.setId(101L);
        when(fileService.getOwned(1L, 101L)).thenReturn(file);
        when(storageService.download("interview/1/2026/12/a.webm"))
                .thenReturn(new ByteArrayInputStream("media-bytes".getBytes(StandardCharsets.UTF_8)));
        when(transcribeClient.transcribe(any(byte[].class), eq("video/webm")))
                .thenReturn(new LocalTranscribeClient.Transcription(transcript, transcript.length(),
                        62.0,
                        List.of(new LocalTranscribeClient.Segment(0, 30000, transcript.substring(0,
                                Math.min(transcript.length(), 10))),
                                new LocalTranscribeClient.Segment(33000, 62000, "后半段")),
                        "small-int8"));
    }

    private static final String TRANSCRIPT =
            "各位老师好，我叫陈晨，本科就读于计算机科学与技术专业，然后项目经历上我主导开发过校园二手交易平台。";

    // ============ 幂等与前置校验 ============

    @Test
    void markRunningZeroShouldSkipEverything() {
        when(asyncTaskMapper.selectById(501L)).thenReturn(task());
        when(asyncTaskMapper.markRunning(501L, 10)).thenReturn(0);

        handler.handle(501L);

        verify(storageService, never()).download(anyString());
        verify(transcribeClient, never()).transcribe(any(), any());
        verify(asyncTaskMapper, never()).finish(any(), any(), any(), any());
    }

    /** 重复消费：报告已存在 → 直接 markSucceeded + FINISHED，不再调转写与模型。 */
    @Test
    void duplicateConsumptionShouldSkipModelAndSucceed() {
        when(asyncTaskMapper.selectById(501L)).thenReturn(task());
        when(asyncTaskMapper.markRunning(501L, 10)).thenReturn(1);
        when(sessionService.payloadMap(any(AsyncTask.class)))
                .thenReturn(Map.of("sessionId", 9L, "fileId", 101L,
                        "objectKey", "interview/1/a.webm", "contentType", "video/webm"));
        InterviewSession session = new InterviewSession();
        session.setId(9L);
        session.setUserId(1L);
        session.setStatus(InterviewSession.STATUS_ANALYZING);
        when(sessionMapper.selectById(9L)).thenReturn(session);
        InterviewReport existing = new InterviewReport();
        existing.setSessionId(9L);
        when(reportMapper.selectBySessionId(9L)).thenReturn(existing);

        handler.handle(501L);

        verify(storageService, never()).download(anyString());
        verify(transcribeClient, never()).transcribe(any(), any());
        verify(llmClient, never()).chatJson(anyList(), anyString(), anyMap(), anyDouble());
        verify(reportMapper, never()).insertIgnore(any(InterviewReport.class));
        verify(sessionMapper).markFinished(9L);
        verify(asyncTaskMapper).finish(eq(501L), eq(AsyncTask.STATUS_SUCCEEDED), any(), isNull());
    }

    @Test
    void missingTaskShouldFailNonRetryable() {
        when(asyncTaskMapper.selectById(501L)).thenReturn(null);
        InterviewAnalyzeException e = assertThrows(InterviewAnalyzeException.class,
                () -> handler.handle(501L));
        assertFalse(e.isRetryable());
    }

    // ============ 转写 ============

    @Test
    void emptyTranscriptShouldFailNonRetryable() {
        stubHappyPath("");
        when(transcribeClient.transcribe(any(byte[].class), eq("video/webm")))
                .thenReturn(new LocalTranscribeClient.Transcription("", 0, 5.0, List.of(), null));

        InterviewAnalyzeException e = assertThrows(InterviewAnalyzeException.class,
                () -> handler.handle(501L));

        assertFalse(e.isRetryable());
        verify(llmClient, never()).chatJson(anyList(), anyString(), anyMap(), anyDouble());
        verify(reportMapper, never()).insertIgnore(any(InterviewReport.class));
    }

    @Test
    void lostMediaShouldFailNonRetryable() {
        stubHappyPath(TRANSCRIPT);
        when(storageService.download(anyString())).thenReturn(null);

        InterviewAnalyzeException e = assertThrows(InterviewAnalyzeException.class,
                () -> handler.handle(501L));
        assertFalse(e.isRetryable());
    }

    @Test
    void transcribeServiceDownShouldBeRetryable() {
        stubHappyPath(TRANSCRIPT);
        when(transcribeClient.transcribe(any(byte[].class), anyString()))
                .thenThrow(new LocalTranscribeClient.TranscribeException("转写服务不可用", true));

        InterviewAnalyzeException e = assertThrows(InterviewAnalyzeException.class,
                () -> handler.handle(501L));
        assertTrue(e.isRetryable());
    }

    // ============ LLM 评分与降级 ============

    /** LLM 一直输出非法 JSON：重试到上限后降级，任务照样 SUCCEEDED，绝不 500。 */
    @Test
    void invalidLlmJsonShouldDegradeNotFail() {
        stubHappyPath(TRANSCRIPT);
        when(llmClient.chatJson(anyList(), anyString(), anyMap(), anyDouble()))
                .thenReturn("对不起，我无法完成这个请求。");

        handler.handle(501L);

        // 1 次正常 + 2 次重试
        verify(llmClient, times(3)).chatJson(anyList(), anyString(), anyMap(), anyDouble());

        ArgumentCaptor<InterviewReport> captor = ArgumentCaptor.forClass(InterviewReport.class);
        verify(reportMapper).insertIgnore(captor.capture());
        InterviewReport report = captor.getValue();
        assertEquals(0, new BigDecimal("60.00").compareTo(report.getTotalScore()));
        assertEquals(0, new BigDecimal("60.00").compareTo(report.getLogicScore()));
        assertEquals(0, new BigDecimal("60.00").compareTo(report.getProfessionalScore()));
        List<?> suggestions = (List<?>) report.getSuggestions();
        assertEquals(1, suggestions.size());
        assertTrue(String.valueOf(suggestions.get(0)).contains("分析降级"));
        assertEquals(9L, report.getSessionId());
        assertEquals(1L, report.getUserId());

        verify(sessionMapper).markFinished(9L);
        ArgumentCaptor<Object> resultCaptor = ArgumentCaptor.forClass(Object.class);
        verify(asyncTaskMapper).finish(eq(501L), eq(AsyncTask.STATUS_SUCCEEDED),
                resultCaptor.capture(), isNull());
        Map<?, ?> result = (Map<?, ?>) resultCaptor.getValue();
        assertEquals(Boolean.TRUE, result.get("degraded"));
    }

    @Test
    void llmThrowingShouldDegradeAfterRetries() {
        stubHappyPath(TRANSCRIPT);
        when(llmClient.chatJson(anyList(), anyString(), anyMap(), anyDouble()))
                .thenThrow(new RuntimeException("model timeout"));

        handler.handle(501L);

        verify(llmClient, times(3)).chatJson(anyList(), anyString(), anyMap(), anyDouble());
        ArgumentCaptor<InterviewReport> captor = ArgumentCaptor.forClass(InterviewReport.class);
        verify(reportMapper).insertIgnore(captor.capture());
        assertEquals(0, new BigDecimal("60.00").compareTo(captor.getValue().getTotalScore()));
        verify(sessionMapper).markFinished(9L);
    }

    @Test
    void validLlmJsonShouldClampScoresAndTruncateSuggestions() {
        stubHappyPath(TRANSCRIPT);
        String llmJson = """
                {"totalScore": 120, "logicScore": -5, "completenessScore": 68.5,
                 "expressionScore": 78, "professionalScore": 69,
                 "sentenceFeedback": [{"startMs": 0, "endMs": 18000, "text": "各位老师好",
                                       "issue": "开场偏快", "level": "warn"}],
                 "suggestions": ["建议一", "建议二", "建议三", "建议四", "建议五"]}
                """;
        when(llmClient.chatJson(anyList(), anyString(), anyMap(), anyDouble())).thenReturn(llmJson);

        handler.handle(501L);

        ArgumentCaptor<InterviewReport> captor = ArgumentCaptor.forClass(InterviewReport.class);
        verify(reportMapper).insertIgnore(captor.capture());
        InterviewReport report = captor.getValue();
        assertEquals(0, new BigDecimal("100.00").compareTo(report.getTotalScore()));
        assertEquals(0, BigDecimal.ZERO.setScale(2).compareTo(report.getLogicScore()));
        assertEquals(0, new BigDecimal("68.50").compareTo(report.getCompletenessScore()));
        List<?> suggestions = (List<?>) report.getSuggestions();
        assertEquals(3, suggestions.size());
        List<?> feedback = (List<?>) report.getSentenceFeedback();
        assertEquals(1, feedback.size());
        Map<?, ?> first = (Map<?, ?>) feedback.get(0);
        assertEquals("WARN", first.get("level"));
        assertEquals(TRANSCRIPT, report.getTranscript());
        assertEquals("small-int8", report.getModelName());
        // metrics 由 Java 侧算：speakRate = charCount / 分钟（62 秒时长）
        BigDecimal expectedRate = InterviewMetricsCalculator.speakRate(TRANSCRIPT.length(), 62.0);
        assertEquals(0, expectedRate.compareTo(report.getSpeakRate()));
        assertEquals(1, report.getFillerCount()); // 「然后」一次
        assertEquals(1, report.getLongPauseCount()); // 30000→33000 间隔 3s
        verify(sessionMapper).markFinished(9L);
        verify(asyncTaskMapper).finish(eq(501L), eq(AsyncTask.STATUS_SUCCEEDED), any(), isNull());
    }

    @Test
    void promptShouldContainReferencePointsForScoringOnly() {
        stubHappyPath(TRANSCRIPT);
        String llmJson = """
                {"totalScore": 72.5, "logicScore": 75, "completenessScore": 68,
                 "expressionScore": 78, "professionalScore": 69,
                 "sentenceFeedback": [], "suggestions": ["建议一"]}
                """;
        when(llmClient.chatJson(anyList(), anyString(), anyMap(), anyDouble())).thenReturn(llmJson);

        handler.handle(501L);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<LlmClient.Msg>> captor = ArgumentCaptor.forClass(List.class);
        verify(llmClient).chatJson(captor.capture(), eq("interview_scoring"), anyMap(),
                anyDouble());
        String userPrompt = captor.getValue().get(1).content();
        assertTrue(userPrompt.contains("评分参考要点"));
        assertTrue(userPrompt.contains("仅用于评分"));
        assertTrue(userPrompt.contains(TRANSCRIPT));
    }

    // ============ 解析纯逻辑 ============

    @Test
    void parseScoringShouldRejectGarbage() {
        assertTrue(handler.parseScoring(null) == null);
        assertTrue(handler.parseScoring("   ") == null);
        assertTrue(handler.parseScoring("not json at all") == null);
        assertTrue(handler.parseScoring("{\"totalScore\":\"很高\"}") == null);
    }

    @Test
    void parseScoringShouldAcceptStrictJson() {
        String raw = """
                {"totalScore": 72.5, "logicScore": 75, "completenessScore": 68,
                 "expressionScore": 78, "professionalScore": 69,
                 "sentenceFeedback": [{"startMs": 0, "endMs": 1000, "text": "t",
                                       "issue": "i", "level": "ERROR"}],
                 "suggestions": ["s1"]}
                """;
        InterviewAnalyzeHandler.Scoring scoring = handler.parseScoring(raw);
        assertFalse(scoring == null);
        assertFalse(scoring.degraded());
        assertEquals(0, new BigDecimal("72.5").compareTo(scoring.totalScore()));
        assertEquals(1, scoring.sentenceFeedback().size());
        assertEquals("ERROR", scoring.sentenceFeedback().get(0).get("level"));
        assertEquals(List.of("s1"), scoring.suggestions());
    }

    @Test
    void clampShouldBoundTo0And100() {
        assertEquals(0, BigDecimal.ZERO.setScale(2)
                .compareTo(InterviewAnalyzeHandler.clamp(new BigDecimal("-3"))));
        assertEquals(0, new BigDecimal("100.00")
                .compareTo(InterviewAnalyzeHandler.clamp(new BigDecimal("130"))));
        assertEquals(0, new BigDecimal("72.50")
                .compareTo(InterviewAnalyzeHandler.clamp(new BigDecimal("72.499"))));
        assertEquals(0, new BigDecimal("60.00")
                .compareTo(InterviewAnalyzeHandler.clamp(null)));
    }
}
