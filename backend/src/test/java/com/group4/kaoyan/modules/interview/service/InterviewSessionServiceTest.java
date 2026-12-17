package com.group4.kaoyan.modules.interview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.interview.dto.SessionCreatedView;
import com.group4.kaoyan.modules.interview.dto.SessionPageView;
import com.group4.kaoyan.modules.interview.dto.SessionStatusView;
import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import com.group4.kaoyan.modules.interview.entity.InterviewSession;
import com.group4.kaoyan.modules.interview.mapper.InterviewQuestionMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewReportMapper;
import com.group4.kaoyan.modules.interview.mapper.InterviewSessionMapper;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.entity.MessageOutbox;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 复试会话：题目必须 PUBLISHED、跨用户 404/403、状态机非法跳转 409、
 * 重复 analyze 幂等、绑定媒体校验、任务与 Outbox 同事务成对写入。
 */
class InterviewSessionServiceTest {

    private InterviewSessionMapper sessionMapper;
    private InterviewQuestionMapper questionMapper;
    private InterviewReportMapper reportMapper;
    private AsyncTaskMapper asyncTaskMapper;
    private OutboxMapper outboxMapper;
    private FileService fileService;
    private InterviewSessionService service;

    @BeforeEach
    void setUp() {
        sessionMapper = mock(InterviewSessionMapper.class);
        questionMapper = mock(InterviewQuestionMapper.class);
        reportMapper = mock(InterviewReportMapper.class);
        asyncTaskMapper = mock(AsyncTaskMapper.class);
        outboxMapper = mock(OutboxMapper.class);
        fileService = mock(FileService.class);
        service = new InterviewSessionService(sessionMapper, questionMapper, reportMapper,
                asyncTaskMapper, outboxMapper, fileService, new ObjectMapper());
    }

    private static InterviewQuestion publishedQuestion() {
        InterviewQuestion question = new InterviewQuestion();
        question.setId(1L);
        question.setSubject("综合");
        question.setCategory("自我介绍");
        question.setContent("请用一分钟做中文自我介绍。");
        question.setReferencePoints("评分参考要点（不返回学生）");
        question.setDifficulty("MEDIUM");
        question.setPrepareSeconds(15);
        question.setAnswerSeconds(120);
        question.setPublishStatus(InterviewQuestion.PUBLISHED);
        return question;
    }

    private static InterviewSession session(long id, long userId, String status) {
        InterviewSession session = new InterviewSession();
        session.setId(id);
        session.setUserId(userId);
        session.setQuestionId(1L);
        session.setStatus(status);
        session.setMediaFileId(101L);
        session.setDurationSeconds(62);
        return session;
    }

    private static FileObject mediaFile(String contentType, long size) {
        FileObject file = new FileObject();
        file.setId(101L);
        file.setScene(FileService.INTERVIEW);
        file.setStatus("READY");
        file.setObjectKey("interview/1/2026/12/a.webm");
        file.setBucketName("kaoyan");
        file.setContentType(contentType);
        file.setFileSize(size);
        return file;
    }

    // ============ 创建会话 ============

    @Test
    void createShouldRejectMissingOrUnpublishedQuestion() {
        when(questionMapper.selectPublishedById(1L)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.create(1L, 1L));
        assertEquals(404, e.getCode());
        verify(sessionMapper, never()).insert(any(InterviewSession.class));
    }

    @Test
    void createShouldInsertCreatedSessionAndReturnSnapshot() {
        when(questionMapper.selectPublishedById(1L)).thenReturn(publishedQuestion());
        doAnswer(invocation -> {
            InterviewSession s = invocation.getArgument(0);
            s.setId(9L);
            return 1;
        }).when(sessionMapper).insert(any(InterviewSession.class));

        SessionCreatedView view = service.create(1L, 1L);

        assertEquals(9L, view.sessionId());
        assertEquals(1L, view.question().id());
        assertEquals("自我介绍", view.question().category());
        assertEquals(15, view.question().prepareSeconds());
        assertEquals(120, view.question().answerSeconds());

        ArgumentCaptor<InterviewSession> captor = ArgumentCaptor.forClass(InterviewSession.class);
        verify(sessionMapper).insert(captor.capture());
        assertEquals(InterviewSession.STATUS_CREATED, captor.getValue().getStatus());
        assertEquals(1L, captor.getValue().getUserId());
    }

    // ============ 绑定媒体 ============

    @Test
    void bindMediaShouldReturn404WhenSessionMissing() {
        when(sessionMapper.selectById(9L)).thenReturn(null);
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(404, e.getCode());
    }

    @Test
    void bindMediaShouldReturn403ForOtherUsersSession() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 2L, "CREATED"));
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(403, e.getCode());
    }

    @Test
    void bindMediaShouldRejectBadDuration() {
        for (Integer duration : new Integer[]{null, 0, 601}) {
            BizException e = assertThrows(BizException.class,
                    () -> service.bindMedia(1L, 9L, 101L, duration));
            assertEquals(400, e.getCode());
        }
    }

    @Test
    void bindMediaShouldRejectNonAudioVideoContentType() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "CREATED"));
        when(fileService.getOwned(1L, 101L)).thenReturn(mediaFile("image/png", 1024L));
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(415, e.getCode());
    }

    @Test
    void bindMediaShouldRejectOversizeFile() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "CREATED"));
        when(fileService.getOwned(1L, 101L))
                .thenReturn(mediaFile("video/webm", 200L * 1024 * 1024 + 1));
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(413, e.getCode());
    }

    @Test
    void bindMediaShouldRejectFileOfOtherUserAs404() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "CREATED"));
        when(fileService.getOwned(1L, 101L)).thenThrow(new BizException(404, "文件不存在"));
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(404, e.getCode());
    }

    @Test
    void bindMediaShouldFail409WhenNotCreated() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "UPLOADED"));
        when(fileService.getOwned(1L, 101L)).thenReturn(mediaFile("video/webm", 1024L));
        when(sessionMapper.bindMedia(eq(9L), eq(1L), eq(101L), eq(62), any())).thenReturn(0);
        BizException e = assertThrows(BizException.class,
                () -> service.bindMedia(1L, 9L, 101L, 62));
        assertEquals(409, e.getCode());
    }

    @Test
    void bindMediaShouldSucceedForAudioAndVideo() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "CREATED"));
        when(fileService.getOwned(1L, 101L)).thenReturn(mediaFile("audio/wav", 1024L));
        when(sessionMapper.bindMedia(eq(9L), eq(1L), eq(101L), eq(62), any())).thenReturn(1);

        SessionStatusView view = service.bindMedia(1L, 9L, 101L, 62);
        assertEquals("UPLOADED", view.status());
        assertEquals(9L, view.sessionId());
    }

    // ============ 发起分析：状态机 ============

    @Test
    void analyzeShouldRejectCreatedSession() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "CREATED"));
        BizException e = assertThrows(BizException.class, () -> service.analyze(1L, 9L));
        assertEquals(409, e.getCode());
        verify(asyncTaskMapper, never()).insert(any(AsyncTask.class));
    }

    @Test
    void analyzeShouldRejectFinishedSession() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "FINISHED"));
        BizException e = assertThrows(BizException.class, () -> service.analyze(1L, 9L));
        assertEquals(409, e.getCode());
        verify(asyncTaskMapper, never()).insert(any(AsyncTask.class));
    }

    @Test
    void analyzeShouldReturn403ForOtherUsersSession() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 2L, "UPLOADED"));
        BizException e = assertThrows(BizException.class, () -> service.analyze(1L, 9L));
        assertEquals(403, e.getCode());
    }

    /** 契约：已是 ANALYZING 幂等返回当前状态（200），不启动第二条任务。 */
    @Test
    void analyzeShouldBeIdempotentWhenAlreadyAnalyzing() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "ANALYZING"));

        SessionStatusView view = service.analyze(1L, 9L);

        assertEquals("ANALYZING", view.status());
        verify(sessionMapper, never()).startAnalyze(anyLong());
        verify(asyncTaskMapper, never()).insert(any(AsyncTask.class));
        verify(outboxMapper, never()).insert(any(MessageOutbox.class));
    }

    @Test
    void analyzeShouldFail409WhenConditionalUpdateLost() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "UPLOADED"));
        when(sessionMapper.startAnalyze(9L)).thenReturn(0);
        BizException e = assertThrows(BizException.class, () -> service.analyze(1L, 9L));
        assertEquals(409, e.getCode());
        verify(asyncTaskMapper, never()).insert(any(AsyncTask.class));
    }

    @Test
    void analyzeShouldWriteTaskAndOutboxInOneShot() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "UPLOADED"));
        when(sessionMapper.startAnalyze(9L)).thenReturn(1);
        when(fileService.getOwned(1L, 101L)).thenReturn(mediaFile("video/webm", 2048L));
        doAnswer(invocation -> {
            AsyncTask task = invocation.getArgument(0);
            task.setId(501L);
            return 1;
        }).when(asyncTaskMapper).insert(any(AsyncTask.class));

        SessionStatusView view = service.analyze(1L, 9L);
        assertEquals("ANALYZING", view.status());

        ArgumentCaptor<AsyncTask> taskCaptor = ArgumentCaptor.forClass(AsyncTask.class);
        verify(asyncTaskMapper).insert(taskCaptor.capture());
        AsyncTask task = taskCaptor.getValue();
        assertEquals(InterviewSessionService.TASK_TYPE, task.getTaskType());
        assertEquals(InterviewSessionService.BIZ_TYPE, task.getBizType());
        assertEquals(9L, task.getBizId());
        assertEquals(1L, task.getUserId());
        assertEquals(AsyncTask.STATUS_PENDING, task.getStatus());
        Map<?, ?> payload = (Map<?, ?>) task.getPayloadJson();
        assertEquals(9L, payload.get("sessionId"));
        assertEquals(101L, payload.get("fileId"));
        assertEquals("interview/1/2026/12/a.webm", payload.get("objectKey"));
        assertEquals("kaoyan", payload.get("bucketName"));
        assertEquals("video/webm", payload.get("contentType"));

        ArgumentCaptor<MessageOutbox> outboxCaptor = ArgumentCaptor.forClass(MessageOutbox.class);
        verify(outboxMapper).insert(outboxCaptor.capture());
        MessageOutbox outbox = outboxCaptor.getValue();
        assertEquals(RabbitTopologyConfig.EXCHANGE, outbox.getExchangeName());
        assertEquals("interview.analyze.task", outbox.getRoutingKey());
        assertEquals("INTERVIEW_ANALYZE_TASK", outbox.getMessageType());
        assertEquals("INTERVIEW:501", outbox.getBizKey());
        assertEquals(MessageOutbox.STATUS_PENDING, outbox.getStatus());
    }

    // ============ 详情与列表 ============

    @Test
    void detailShouldReturn403ForOtherUser() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 2L, "FINISHED"));
        BizException e = assertThrows(BizException.class, () -> service.detail(1L, 9L));
        assertEquals(403, e.getCode());
    }

    @Test
    void detailShouldReturn404WhenMissing() {
        when(sessionMapper.selectById(9L)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.detail(1L, 9L));
        assertEquals(404, e.getCode());
    }

    @Test
    void detailShouldNotLoadReportUnlessFinished() {
        when(sessionMapper.selectById(9L)).thenReturn(session(9L, 1L, "ANALYZING"));
        when(questionMapper.selectById(1L)).thenReturn(publishedQuestion());

        var view = service.detail(1L, 9L);

        assertEquals("ANALYZING", view.status());
        assertTrue(view.report() == null);
        verify(reportMapper, never()).selectBySessionId(anyLong());
    }

    @Test
    void listShouldClampPageAndSize() {
        when(sessionMapper.countByUser(1L)).thenReturn(0L);
        when(sessionMapper.selectPageByUser(eq(1L), anyInt(), anyInt())).thenReturn(List.of());

        SessionPageView page = service.list(1L, 0, 500);

        assertEquals(0L, page.total());
        // page 0 → 第 1 页（offset 0），size 500 → 上限 100
        verify(sessionMapper).selectPageByUser(1L, 0, 100);
    }

    @Test
    void markSessionFailedShouldTruncateTo500Chars() {
        service.markSessionFailed(9L, "x".repeat(600));
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(sessionMapper).markFailed(eq(9L), captor.capture());
        assertEquals(500, captor.getValue().length());
    }
}
