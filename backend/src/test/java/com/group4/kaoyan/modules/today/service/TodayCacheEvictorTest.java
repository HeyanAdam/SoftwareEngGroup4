package com.group4.kaoyan.modules.today.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.*;

@DisplayName("今日页缓存失效")
class TodayCacheEvictorTest {

    private final TodayCacheService cacheService = mock(TodayCacheService.class);
    private final TodayCacheEvictor evictor = new TodayCacheEvictor(cacheService);

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    @DisplayName("无事务上下文：立即删除")
    void evictsImmediatelyWithoutTransaction() {
        evictor.evictAfterCommit(10001L);
        verify(cacheService).evict(10001L);
    }

    @Test
    @DisplayName("有事务：提交前不删，afterCommit 才删")
    void evictsOnlyAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();

        evictor.evictAfterCommit(10001L);

        verify(cacheService, never()).evict(anyLong());
        assertFalse(TransactionSynchronizationManager.getSynchronizations().isEmpty());

        TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

        verify(cacheService).evict(10001L);
    }

    @Test
    @DisplayName("userId 为空什么都不做；缓存异常不向上抛")
    void ignoresNullAndSwallowsFailure() {
        evictor.evictAfterCommit(null);
        verifyNoInteractions(cacheService);

        doThrow(new IllegalStateException("redis down")).when(cacheService).evict(10001L);
        evictor.evict(10001L);
        verify(cacheService).evict(10001L);
    }
}