package com.group4.kaoyan.platform.cleanup;

import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import com.group4.kaoyan.platform.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class ResourceCleanupServiceTest {

    private ResourceCleanupMapper mapper;
    private VectorStore vectorStore;
    private StorageService storageService;
    private ResourceCleanupService service;

    @BeforeEach
    void setUp() {
        mapper = mock(ResourceCleanupMapper.class);
        vectorStore = mock(VectorStore.class);
        storageService = mock(StorageService.class);
        service = new ResourceCleanupService(mapper, vectorStore, storageService);
        ReflectionTestUtils.setField(service, "batchSize", 20);
    }

    @Test
    void completedExternalDeleteMarksTaskDone() {
        ResourceCleanupTask task = task(ResourceCleanupTask.TYPE_OBJECT_STORAGE, "docs/a.pdf");
        when(mapper.selectDue(any(), eq(20))).thenReturn(List.of(task));
        when(mapper.claim(1L)).thenReturn(1);

        int completed = service.processDue();

        verify(storageService).delete("docs/a.pdf");
        verify(mapper).markDone(1L);
        verify(mapper, never()).markFailed(any(), anyString(), any(), anyString(), any());
        org.junit.jupiter.api.Assertions.assertEquals(1, completed);
    }

    @Test
    void failedExternalDeleteStaysInOutboxForRetry() {
        ResourceCleanupTask task = task(ResourceCleanupTask.TYPE_VECTOR_DOC, "42");
        when(mapper.selectDue(any(), eq(20))).thenReturn(List.of(task));
        when(mapper.claim(1L)).thenReturn(1);
        doThrow(new IllegalStateException("milvus unavailable")).when(vectorStore).deleteByDocId(42L);

        service.processDue();

        verify(mapper).markFailed(
                eq(1L),
                eq(ResourceCleanupTask.STATUS_RETRY_WAIT),
                any(LocalDateTime.class),
                contains("milvus unavailable"),
                isNull());
        verify(mapper, never()).markDone(any());
    }

    private static ResourceCleanupTask task(String type, String key) {
        ResourceCleanupTask task = new ResourceCleanupTask();
        task.setId(1L);
        task.setTaskType(type);
        task.setResourceKey(key);
        task.setStatus(ResourceCleanupTask.STATUS_PENDING);
        task.setAttempts(0);
        return task;
    }
}
