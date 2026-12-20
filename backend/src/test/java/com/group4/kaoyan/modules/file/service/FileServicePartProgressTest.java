package com.group4.kaoyan.modules.file.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.entity.FileUploadPart;
import com.group4.kaoyan.modules.file.entity.FileUploadSession;
import com.group4.kaoyan.modules.file.mapper.FileObjectMapper;
import com.group4.kaoyan.modules.file.mapper.UploadPartMapper;
import com.group4.kaoyan.modules.file.mapper.UploadSessionMapper;
import com.group4.kaoyan.platform.storage.StorageService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("分片上传进度、合并与分片清理")
class FileServicePartProgressTest {

    private final FileObjectMapper fileObjectMapper = mock(FileObjectMapper.class);
    private final UploadSessionMapper sessionMapper = mock(UploadSessionMapper.class);
    private final UploadPartMapper partMapper = mock(UploadPartMapper.class);
    private final StorageService storageService = mock(StorageService.class);
    private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
    // 新增的杀毒扩展点：单测里用"Noop"实现（scan 恒返回 null = 无病毒）
    private final com.group4.kaoyan.platform.security.upload.MalwareScanner malwareScanner =
            new com.group4.kaoyan.platform.security.upload.NoopMalwareScanner();
    private final FileService service = new FileService(
            fileObjectMapper, sessionMapper, partMapper, storageService, transactionTemplate, malwareScanner);

    @Test
    @DisplayName("查询会话返回已传序号和缺失序号")
    void getSessionReturnsExactPartIndexes() {
        FileUploadSession session = session(72);
        List<Integer> uploaded = IntStream.rangeClosed(1, 71).boxed().toList();
        when(sessionMapper.selectByIdForUser(7L, 9L)).thenReturn(session);
        when(partMapper.selectUploadedNumbers(7L)).thenReturn(uploaded);

        FileUploadSession result = service.getSession(9L, 7L);

        assertEquals(uploaded, result.getUploadedParts());
        assertEquals(List.of(72), result.getMissingParts());
        assertEquals(71, result.getUploadedCount());
    }

    @Test
    @DisplayName("71/72 时拒绝合并并明确指出缺少第 72 片")
    void completeRejectsMissingPartWithExactIndex() {
        FileUploadSession session = session(72);
        when(sessionMapper.selectByIdForUser(7L, 9L)).thenReturn(session);
        when(partMapper.selectUploadedNumbers(7L))
                .thenReturn(IntStream.rangeClosed(1, 71).boxed().toList());

        BizException error = assertThrows(BizException.class,
                () -> service.complete(9L, 7L, "STUDY_MATERIAL"));

        assertTrue(error.getMessage().contains("缺少分片：72"));
        verifyNoInteractions(storageService);
    }

    @Test
    @DisplayName("取消会话时删除已上传的分片对象与分片行")
    void cancelSessionDeletesUploadedPartObjects() {
        FileUploadSession session = session(2);
        when(sessionMapper.selectByIdForUser(7L, 9L)).thenReturn(session);
        when(sessionMapper.cancel(7L)).thenReturn(1);
        when(partMapper.selectBySession(7L)).thenReturn(List.of(
                uploadedPart(1, "tmp/STUDY_MATERIAL/9/s1/p1"),
                uploadedPart(2, "tmp/STUDY_MATERIAL/9/s1/p2")));

        service.cancelSession(9L, 7L);

        verify(storageService).delete("tmp/STUDY_MATERIAL/9/s1/p1");
        verify(storageService).delete("tmp/STUDY_MATERIAL/9/s1/p2");
        verify(partMapper).deleteBySession(7L);
    }

    @Test
    @DisplayName("合并成功后写入文件记录并清理分片对象与分片行")
    void completeCleansPartsAfterSuccess() {
        runTransactionsInline();
        FileUploadSession session = session(2);
        session.setFileSize(10L * 1024 * 1024 + 3);
        stubCompletePrerequisites(session);
        when(sessionMapper.markCompleted(eq(7L), anyString())).thenReturn(1);

        FileObject result = service.complete(9L, 7L, "STUDY_MATERIAL");

        assertNotNull(result);
        verify(fileObjectMapper).insert(any(FileObject.class));
        verify(sessionMapper).markCompleted(eq(7L),
                argThat(key -> key.startsWith("STUDY_MATERIAL/9/") && key.endsWith(".pdf")));
        verify(storageService).delete("tmp/STUDY_MATERIAL/9/s1/p1");
        verify(storageService).delete("tmp/STUDY_MATERIAL/9/s1/p2");
        verify(partMapper).deleteBySession(7L);
        verify(sessionMapper, never()).updateStatus(eq(7L), anyString());
    }

    @Test
    @DisplayName("markCompleted 返回 0 时回滚事务、删除成品对象并返回 409")
    void completeAbortsWhenSessionStateChanges() {
        runTransactionsInline();
        stubCompletePrerequisites(session(2));
        when(sessionMapper.markCompleted(eq(7L), anyString())).thenReturn(0);

        BizException error = assertThrows(BizException.class,
                () -> service.complete(9L, 7L, "STUDY_MATERIAL"));

        assertEquals(409, error.getCode());
        verify(storageService).delete(argThat((String key) -> key.endsWith(".pdf")));
        verify(sessionMapper, never()).updateStatus(eq(7L), anyString());
        verify(partMapper, never()).deleteBySession(7L);
    }

    @Test
    @DisplayName("写文件记录异常时标记会话 FAILED 并删除成品对象")
    void completeMarksFailedWhenInsertFails() {
        runTransactionsInline();
        stubCompletePrerequisites(session(2));
        doThrow(new IllegalStateException("db down"))
                .when(fileObjectMapper).insert(any(FileObject.class));

        BizException error = assertThrows(BizException.class,
                () -> service.complete(9L, 7L, "STUDY_MATERIAL"));

        assertEquals(500, error.getCode());
        verify(storageService).delete(argThat((String key) -> key.endsWith(".pdf")));
        verify(sessionMapper).updateStatus(7L, FileUploadSession.STATUS_FAILED);
        verify(partMapper, never()).deleteBySession(7L);
    }

    @Test
    @DisplayName("FAILED 会话保留分片，可再次 complete 合并成功")
    void completeRetriesFailedSession() {
        runTransactionsInline();
        FileUploadSession session = session(2);
        session.setStatus(FileUploadSession.STATUS_FAILED);
        session.setFileSize(10L * 1024 * 1024 + 3);
        stubCompletePrerequisites(session);
        when(sessionMapper.markCompleted(eq(7L), anyString())).thenReturn(1);

        FileObject result = service.complete(9L, 7L, "STUDY_MATERIAL");

        assertNotNull(result);
        verify(sessionMapper).tryStartMerging(7L);
        verify(fileObjectMapper).insert(any(FileObject.class));
    }

    @Test
    @DisplayName("complete 传入与初始化不一致的场景时拒绝合并")
    void completeRejectsSceneMismatch() {
        when(sessionMapper.selectByIdForUser(7L, 9L)).thenReturn(session(2));

        BizException error = assertThrows(BizException.class,
                () -> service.complete(9L, 7L, "AVATAR"));

        assertEquals(400, error.getCode());
        assertTrue(error.getMessage().contains("场景"));
        verifyNoInteractions(storageService, partMapper);
    }

    @Test
    @DisplayName("直传先校验扩展名：非法扩展名不查秒传也不写对象")
    void uploadValidatesBeforeFastPath() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "payload.exe", "application/octet-stream", new byte[]{1, 2, 3});

        BizException error = assertThrows(BizException.class,
                () -> service.upload(9L, "STUDY_MATERIAL", file));

        assertEquals(415, error.getCode());
        verifyNoInteractions(fileObjectMapper, storageService);
    }

    @Test
    @DisplayName("秒传按同用户+同内容+同场景命中，命中时不写对象")
    void uploadFastPathMatchesScene() {
        MockMultipartFile file = new MockMultipartFile("file", "notes.pdf", "application/pdf",
                "%PDF-1.7\nbody".getBytes(StandardCharsets.UTF_8));
        FileObject existing = new FileObject();
        existing.setId(55L);
        existing.setScene("STUDY_MATERIAL");
        existing.setStatus("READY");
        when(fileObjectMapper.selectByOwnerAndHash(eq(9L), anyString(), eq("STUDY_MATERIAL")))
                .thenReturn(existing);

        FileObject result = service.upload(9L, "STUDY_MATERIAL", file);

        assertEquals(55L, result.getId());
        verify(fileObjectMapper).selectByOwnerAndHash(eq(9L), anyString(), eq("STUDY_MATERIAL"));
        verifyNoInteractions(storageService);
    }

    @Test
    @DisplayName("删除文件先删对象再逻辑删除")
    void deleteRemovesObjectBeforeRecord() {
        FileObject file = readyFile();
        when(fileObjectMapper.selectByIdForOwner(5L, 9L)).thenReturn(file);
        when(fileObjectMapper.logicDelete(5L, 9L)).thenReturn(1);

        service.delete(9L, 5L);

        InOrder order = inOrder(storageService, fileObjectMapper);
        order.verify(storageService).delete("STUDY_MATERIAL/9/2026/12/x.pdf");
        order.verify(fileObjectMapper).logicDelete(5L, 9L);
    }

    @Test
    @DisplayName("删除对象失败时保留记录，允许重试")
    void deleteKeepsRecordWhenStorageFails() {
        when(fileObjectMapper.selectByIdForOwner(5L, 9L)).thenReturn(readyFile());
        doThrow(new IllegalStateException("minio down"))
                .when(storageService).delete("STUDY_MATERIAL/9/2026/12/x.pdf");

        assertThrows(IllegalStateException.class, () -> service.delete(9L, 5L));

        verify(fileObjectMapper, never()).logicDelete(anyLong(), anyLong());
    }

    private static FileObject readyFile() {
        FileObject file = new FileObject();
        file.setId(5L);
        file.setOwnerUserId(9L);
        file.setScene("STUDY_MATERIAL");
        file.setObjectKey("STUDY_MATERIAL/9/2026/12/x.pdf");
        file.setStatus("READY");
        return file;
    }

    private void stubCompletePrerequisites(FileUploadSession session) {
        when(sessionMapper.selectByIdForUser(7L, 9L)).thenReturn(session);
        when(partMapper.selectUploadedNumbers(7L)).thenReturn(List.of(1, 2));
        when(partMapper.selectBySession(7L)).thenReturn(List.of(
                uploadedPart(1, "tmp/STUDY_MATERIAL/9/s1/p1"),
                uploadedPart(2, "tmp/STUDY_MATERIAL/9/s1/p2")));
        when(sessionMapper.tryStartMerging(7L)).thenReturn(1);
        when(storageService.download(anyString()))
                .thenAnswer(invocation -> new ByteArrayInputStream("%PDF-1.7".getBytes(StandardCharsets.UTF_8)));
    }

    private void runTransactionsInline() {
        when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(org.springframework.transaction.TransactionStatus.class));
        });
    }

    private static FileUploadPart uploadedPart(int number, String objectKey) {
        FileUploadPart part = new FileUploadPart();
        part.setSessionId(7L);
        part.setPartNumber(number);
        part.setObjectKey(objectKey);
        part.setStatus(FileUploadPart.STATUS_UPLOADED);
        return part;
    }

    private FileUploadSession session(int partCount) {
        FileUploadSession session = new FileUploadSession();
        session.setId(7L);
        session.setUserId(9L);
        session.setOriginalFilename("large.pdf");
        session.setFileSize(357L * 1024 * 1024);
        session.setContentType("application/pdf");
        session.setPartSize(5 * 1024 * 1024);
        session.setPartCount(partCount);
        session.setUploadedCount(0);
        session.setBucketName("kaoyan-files");
        session.setObjectKey("tmp/STUDY_MATERIAL/9/test");
        session.setStatus(FileUploadSession.STATUS_UPLOADING);
        return session;
    }
}
