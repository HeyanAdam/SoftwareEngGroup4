package com.group4.kaoyan.platform.scheduling;

import com.group4.kaoyan.platform.idempotency.IdempotencyService;
import com.group4.kaoyan.platform.idempotency.mapper.IdempotencyMapper;
import com.group4.kaoyan.platform.messaging.entity.AsyncTask;
import com.group4.kaoyan.platform.messaging.mapper.AsyncTaskMapper;
import com.group4.kaoyan.platform.messaging.mapper.OutboxMapper;
import com.group4.kaoyan.platform.messaging.service.AsyncTaskService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SchedulerBusinessSafetyTest {

    @Test
    void twoRecoveryInstancesOnlyCountConditionalUpdateWinner() {
        AsyncTaskMapper mapper = mock(AsyncTaskMapper.class);
        AsyncTaskService first = new AsyncTaskService(mapper, mock(OutboxMapper.class));
        AsyncTaskService second = new AsyncTaskService(mapper, mock(OutboxMapper.class));
        AsyncTask task1 = task(1L);
        AsyncTask task2 = task(2L);
        when(mapper.selectStaleRunning(any(), anyInt())).thenReturn(List.of(task1, task2));
        when(mapper.recover(1L)).thenReturn(1, 0);
        when(mapper.recover(2L)).thenReturn(0, 0);

        int firstCount = first.recoverStaleTasks();
        int secondCount = second.recoverStaleTasks();

        assertEquals(1, firstCount);
        assertEquals(0, secondCount);
    }

    @Test
    void secondIdempotencyCleanerFindsNothingAfterFirstDrainedExpiredRows() {
        IdempotencyMapper mapper = mock(IdempotencyMapper.class);
        IdempotencyService first = new IdempotencyService(mapper);
        IdempotencyService second = new IdempotencyService(mapper);
        when(mapper.deleteExpired(1000)).thenReturn(1000, 0);

        int firstCount = first.cleanup();
        int secondCount = second.cleanup();

        assertEquals(1000, firstCount);
        assertEquals(0, secondCount);
    }

    private static AsyncTask task(Long id) {
        AsyncTask task = new AsyncTask();
        task.setId(id);
        task.setStatus(AsyncTask.STATUS_RUNNING);
        return task;
    }
}
