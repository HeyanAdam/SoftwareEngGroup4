package com.group4.kaoyan.platform.cleanup;

import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 删除数据库记录前，先把向量/对象清理任务写入同一事务。
 * 外部系统执行失败时任务留在表内按指数退避重试，数据库回滚不会造成外部资源已删。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ResourceCleanupService {

    private static final int MAX_ATTEMPTS = 20;
    private static final int STUCK_MINUTES = 5;

    private final ResourceCleanupMapper mapper;
    private final VectorStore vectorStore;
    private final StorageService storageService;

    @Value("${kaoyan.cleanup.batch-size:50}")
    private int batchSize;

    public void enqueueVectorByDoc(Long docId) {
        if (docId != null) {
            mapper.enqueue(ResourceCleanupTask.TYPE_VECTOR_DOC, String.valueOf(docId));
        }
    }

    public void enqueueVectorByKb(Long kbId) {
        if (kbId != null) {
            mapper.enqueue(ResourceCleanupTask.TYPE_VECTOR_KB, String.valueOf(kbId));
        }
    }

    public void enqueueObject(String objectKey) {
        if (objectKey != null && !objectKey.isBlank()) {
            mapper.enqueue(ResourceCleanupTask.TYPE_OBJECT_STORAGE, objectKey);
        }
    }

    public int processDue() {
        LocalDateTime now = LocalDateTime.now();
        mapper.resetStuck(now.minusMinutes(STUCK_MINUTES));
        List<ResourceCleanupTask> due = mapper.selectDue(now, Math.max(1, batchSize));
        int completed = 0;
        for (ResourceCleanupTask task : due) {
            if (mapper.claim(task.getId()) == 0) {
                continue;
            }
            try {
                execute(task);
                mapper.markDone(task.getId());
                completed++;
            } catch (Exception e) {
                recordFailure(task, e);
            }
        }
        return completed;
    }

    private void execute(ResourceCleanupTask task) {
        switch (task.getTaskType()) {
            case ResourceCleanupTask.TYPE_VECTOR_DOC ->
                    vectorStore.deleteByDocId(Long.parseLong(task.getResourceKey()));
            case ResourceCleanupTask.TYPE_VECTOR_KB ->
                    vectorStore.deleteByKbId(Long.parseLong(task.getResourceKey()));
            case ResourceCleanupTask.TYPE_OBJECT_STORAGE ->
                    storageService.delete(task.getResourceKey());
            default -> throw new IllegalArgumentException("未知清理任务类型：" + task.getTaskType());
        }
    }

    private void recordFailure(ResourceCleanupTask task, Exception error) {
        int attempts = (task.getAttempts() == null ? 0 : task.getAttempts()) + 1;
        boolean exhausted = attempts >= MAX_ATTEMPTS;
        long delaySeconds = Math.min(600L, 1L << Math.min(10, attempts - 1));
        String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
        if (message.length() > 1000) {
            message = message.substring(0, 1000);
        }
        LocalDateTime now = LocalDateTime.now();
        mapper.markFailed(
                task.getId(),
                exhausted ? ResourceCleanupTask.STATUS_FAILED : ResourceCleanupTask.STATUS_RETRY_WAIT,
                exhausted ? null : now.plusSeconds(delaySeconds),
                message,
                exhausted ? now : null);
        log.error("外部资源清理失败 taskId={} type={} resource={} attempts={} final={}：{}",
                task.getId(), task.getTaskType(), task.getResourceKey(),
                attempts, exhausted, message, error);
    }
}
