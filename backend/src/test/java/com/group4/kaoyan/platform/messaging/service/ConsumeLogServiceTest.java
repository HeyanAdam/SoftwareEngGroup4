package com.group4.kaoyan.platform.messaging.service;

import com.group4.kaoyan.platform.messaging.entity.ConsumeLog;
import com.group4.kaoyan.platform.messaging.mapper.ConsumeLogMapper;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConsumeLogServiceTest {

    @Test
    void deadLetterIsResetToNewWithFreshRetryBudget() {
        ConsumeLogMapper mapper = mock(ConsumeLogMapper.class);
        ConsumeLogService service = new ConsumeLogService(mapper);
        ConsumeLog dead = log(ConsumeLog.STATUS_DEAD_LETTER, 3);
        doThrow(new DuplicateKeyException("duplicate")).when(mapper).insert(any());
        when(mapper.selectByMessage("message-1", "consumer-1")).thenReturn(dead);
        when(mapper.resetProcessing(eq(9L), any(LocalDateTime.class))).thenReturn(1);

        ConsumeLogService.Begin result = service.begin("message-1", "consumer-1", "biz");

        assertEquals(ConsumeLogService.Decision.NEW, result.decision());
        assertEquals(0, result.retryCount());
        verify(mapper).resetProcessing(eq(9L), any(LocalDateTime.class));
    }

    @Test
    void lostResetRaceIsReclassifiedInsteadOfReturningNew() {
        ConsumeLogMapper mapper = mock(ConsumeLogMapper.class);
        ConsumeLogService service = new ConsumeLogService(mapper);
        ConsumeLog dead = log(ConsumeLog.STATUS_DEAD_LETTER, 3);
        ConsumeLog processing = log(ConsumeLog.STATUS_PROCESSING, 0);
        processing.setUpdateTime(LocalDateTime.now());
        doThrow(new DuplicateKeyException("duplicate")).when(mapper).insert(any());
        when(mapper.selectByMessage("message-1", "consumer-1")).thenReturn(dead, processing);
        when(mapper.resetProcessing(eq(9L), any(LocalDateTime.class))).thenReturn(0);

        ConsumeLogService.Begin result = service.begin("message-1", "consumer-1", "biz");

        assertEquals(ConsumeLogService.Decision.IN_FLIGHT, result.decision());
    }

    @Test
    void resetSqlAcceptsDeadLetterAndClearsRetryCount() throws Exception {
        String xml = Files.readString(Path.of(
                "src/main/resources/mapper/messaging/ConsumeLogMapper.xml"));
        String resetBlock = xml.substring(
                xml.indexOf("<update id=\"resetProcessing\">"),
                xml.indexOf("</update>", xml.indexOf("<update id=\"resetProcessing\">")));

        assertTrue(resetBlock.contains("retry_count = 0"));
        assertTrue(resetBlock.contains("DEAD_LETTER"));
        assertTrue(resetBlock.contains("update_time &lt; #{staleBefore}"));
    }

    private static ConsumeLog log(String status, int retries) {
        ConsumeLog log = new ConsumeLog();
        log.setId(9L);
        log.setStatus(status);
        log.setRetryCount(retries);
        log.setUpdateTime(LocalDateTime.now().minusHours(1));
        return log;
    }
}
