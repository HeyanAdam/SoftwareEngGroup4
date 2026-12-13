package com.group4.kaoyan.modules.imagequestion.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.modules.imagequestion.mapper.ImageQuestionTaskMapper;
import com.group4.kaoyan.platform.messaging.RabbitTopologyConfig;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.entity.MessageOutbox;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 图片题任务：创建时任务与 Outbox 必须成对写入，状态对外折叠正确。 */
class ImageQuestionTaskServiceTest {

    private ImageQuestionTaskMapper taskMapper;
    private AsyncTaskMapper asyncTaskMapper;
    private OutboxMapper outboxMapper;
    private FileService fileService;
    private ImageQuestionTaskService service;

    @BeforeEach
    void setUp() {
        taskMapper = mock(ImageQuestionTaskMapper.class);
        asyncTaskMapper = mock(AsyncTaskMapper.class);
        outboxMapper = mock(OutboxMapper.class);
        fileService = mock(FileService.class);
        service = new ImageQuestionTaskService(taskMapper, asyncTaskMapper, outboxMapper,
                fileService, new ObjectMapper());
    }

    @Test
    void createShouldWriteTaskAndOutboxInOneShot() {
        FileObject file = new FileObject();
        file.setId(101L);
        file.setScene(FileService.QUESTION_IMAGE);
        file.setStatus("READY");
        file.setObjectKey("QUESTION_IMAGE/1/2026/12/a.png");
        file.setBucketName("kaoyan-files");
        file.setContentType("image/png");
        file.setFileSize(2048L);
        when(fileService.getOwned(1L, 101L)).thenReturn(file);
        doAnswer(invocation -> {
            AsyncTask task = invocation.getArgument(0);
            task.setId(501L);
            return 1;
        }).when(asyncTaskMapper).insert(any(AsyncTask.class));

        ImageQuestionTaskService.Created created = service.create(1L, 101L, "第三步怎么变形？");

        assertEquals(501L, created.taskId());
        assertEquals("QUEUED", created.status());

        ArgumentCaptor<AsyncTask> taskCaptor = ArgumentCaptor.forClass(AsyncTask.class);
        verify(asyncTaskMapper).insert(taskCaptor.capture());
        assertEquals(AsyncTask.TYPE_IMAGE_QUESTION, taskCaptor.getValue().getTaskType());
        assertEquals(AsyncTask.BIZ_IMAGE_QUESTION, taskCaptor.getValue().getBizType());
        assertEquals(AsyncTask.STATUS_PENDING, taskCaptor.getValue().getStatus());
        assertTrue(((Map<?, ?>) taskCaptor.getValue().getPayloadJson()).containsKey("objectKey"));

        ArgumentCaptor<MessageOutbox> outboxCaptor = ArgumentCaptor.forClass(MessageOutbox.class);
        verify(outboxMapper).insert(outboxCaptor.capture());
        MessageOutbox outbox = outboxCaptor.getValue();
        assertEquals(RabbitTopologyConfig.EXCHANGE, outbox.getExchangeName());
        assertEquals(RabbitTopologyConfig.IMAGE_QUESTION_ROUTING_KEY, outbox.getRoutingKey());
        assertEquals("IMAGE_QUESTION_TASK", outbox.getMessageType());
        assertEquals("IMAGE_QUESTION:501", outbox.getBizKey());
        assertEquals(MessageOutbox.STATUS_PENDING, outbox.getStatus());
    }

    @Test
    void createShouldRejectNonQuestionImageFile() {
        FileObject file = new FileObject();
        file.setId(7L);
        file.setScene("STUDY_MATERIAL");
        file.setStatus("READY");
        when(fileService.getOwned(1L, 7L)).thenReturn(file);

        BizException e = assertThrows(BizException.class, () -> service.create(1L, 7L, null));
        assertTrue(e.getMessage().contains("题目图片"));
        verify(outboxMapper, never()).insert(any(MessageOutbox.class));
    }

    @Test
    void createShouldRejectTooLongExtraQuestion() {
        FileObject file = new FileObject();
        file.setId(8L);
        file.setScene(FileService.QUESTION_IMAGE);
        file.setStatus("READY");
        when(fileService.getOwned(1L, 8L)).thenReturn(file);

        String extra = "x".repeat(501);
        assertThrows(BizException.class, () -> service.create(1L, 8L, extra));
    }

    @Test
    void getShouldHideOthersTaskAsNotFound() {
        when(taskMapper.selectOwned(999L, 1L, AsyncTask.TYPE_IMAGE_QUESTION)).thenReturn(null);
        BizException e = assertThrows(BizException.class, () -> service.get(1L, 999L));
        assertEquals(404, e.getCode());
    }

    @Test
    void retryShouldRejectSucceededTask() {
        AsyncTask task = new AsyncTask();
        task.setId(5L);
        task.setStatus(AsyncTask.STATUS_SUCCEEDED);
        task.setTaskType(AsyncTask.TYPE_IMAGE_QUESTION);
        when(taskMapper.selectOwned(5L, 1L, AsyncTask.TYPE_IMAGE_QUESTION)).thenReturn(task);
        assertThrows(BizException.class, () -> service.retry(1L, 5L));
    }

    @Test
    void retryShouldRequeueFailedTask() {
        AsyncTask task = new AsyncTask();
        task.setId(6L);
        task.setStatus(AsyncTask.STATUS_FAILED);
        task.setTaskType(AsyncTask.TYPE_IMAGE_QUESTION);
        task.setPayloadJson(Map.of("fileId", 101, "extraQuestion", "为什么"));
        when(taskMapper.selectOwned(6L, 1L, AsyncTask.TYPE_IMAGE_QUESTION)).thenReturn(task);
        when(taskMapper.requeue(6L)).thenReturn(1);

        ImageQuestionTaskService.Created created = service.retry(1L, 6L);
        assertEquals("QUEUED", created.status());
        verify(outboxMapper).insert(any(MessageOutbox.class));
    }

    @Test
    void externalStatusShouldFoldInternalStates() {
        assertEquals("QUEUED", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_PENDING));
        assertEquals("QUEUED", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_RETRY_WAIT));
        assertEquals("PROCESSING", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_RUNNING));
        assertEquals("SUCCEEDED", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_SUCCEEDED));
        assertEquals("FAILED", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_FAILED));
        assertEquals("CANCELLED", ImageQuestionTaskService.externalStatus(AsyncTask.STATUS_CANCELLED));
    }

    @Test
    void failedTaskShouldReportRetryable() {
        AsyncTask task = new AsyncTask();
        task.setId(9L);
        task.setStatus(AsyncTask.STATUS_FAILED);
        task.setTaskType(AsyncTask.TYPE_IMAGE_QUESTION);
        task.setPayloadJson(Map.of("fileId", 101));
        task.setResultJson(Map.of("retryable", false));
        when(taskMapper.selectOwned(9L, 1L, AsyncTask.TYPE_IMAGE_QUESTION)).thenReturn(task);

        var view = service.get(1L, 9L);
        assertEquals("FAILED", view.status());
        assertTrue(!view.retryable());
        assertEquals(101L, view.fileId());
        assertNotNull(view.status());
    }

    /** 库里 payload_json / result_json 是字符串，读回来必须能解析（端到端踩过的坑） */
    @Test
    void stringJsonShouldBeParsed() throws Exception {
        AsyncTask task = new AsyncTask();
        task.setId(11L);
        task.setStatus(AsyncTask.STATUS_SUCCEEDED);
        task.setTaskType(AsyncTask.TYPE_IMAGE_QUESTION);
        task.setPayloadJson("{\"fileId\":101,\"extraQuestion\":\"#mock:MathNormal\"}");
        task.setResultJson("{\"subject\":\"MATH\",\"questionText\":\"求单调区间\",\"formulas\":[],\"options\":[],"
                + "\"knowledgePoints\":[\"单调性\"],\"confidence\":0.93}");
        when(taskMapper.selectOwned(11L, 1L, AsyncTask.TYPE_IMAGE_QUESTION)).thenReturn(task);

        var view = service.get(1L, 11L);
        assertEquals(101L, view.fileId());
        assertEquals("#mock:MathNormal", view.extraQuestion());
        assertNotNull(view.recognition());
        assertEquals("求单调区间", view.recognition().questionText());
        assertEquals(0.93, view.recognition().confidence(), 0.0001);
    }
}