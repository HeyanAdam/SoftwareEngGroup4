package com.group4.kaoyan.modules.audit.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.audit.entity.AuditLogRecord;
import com.group4.kaoyan.modules.audit.mapper.AuditLogMapper;
import com.group4.kaoyan.modules.audit.support.AuditSnapshotService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 按审计日志恢复的服务层测试：恢复必须留痕，且回滚后仍有可追溯记录。 */
class AuditLogServiceRestoreTest {

    private final AuditLogMapper mapper = mock(AuditLogMapper.class);
    private final AuditSnapshotService snapshotService = mock(AuditSnapshotService.class);
    private final AuditLogService service = new AuditLogService(mapper, snapshotService);

    private AuditLogRecord recordWithBefore() {
        AuditLogRecord record = new AuditLogRecord();
        record.setId(101L);
        record.setModule("admin");
        record.setAction("UPDATE_STATUS");
        record.setResourceType("USER");
        record.setResourceId("7");
        record.setBeforeJson(Map.of("status", 1));
        record.setCreateTime(LocalDateTime.now());
        return record;
    }

    @Test
    @DisplayName("恢复成功：回写目标行并再写一条 RESTORE_BY_LOG 审计")
    void restoreWritesTraceRecord() {
        when(mapper.selectById(101L)).thenReturn(recordWithBefore());
        when(snapshotService.restore(eq("USER"), eq("7"), any())).thenReturn(List.of("status"));

        AuditLogService.RestoreOutcome outcome = service.restore(101L, 9L, "127.0.0.1", "req-1");

        assertThat(outcome.restoredColumns()).containsExactly("status");
        assertThat(outcome.resourceType()).isEqualTo("USER");
        assertThat(outcome.resourceId()).isEqualTo("7");
        // 恢复结果由 restore 直接返回，调用方不需要再查一次审计记录
        verify(mapper).selectById(101L);
        ArgumentCaptor<AuditLogRecord> captor = ArgumentCaptor.forClass(AuditLogRecord.class);
        verify(mapper).insert(captor.capture());
        AuditLogRecord trace = captor.getValue();
        assertThat(trace.getAction()).isEqualTo("RESTORE_BY_LOG");
        assertThat(trace.getModule()).isEqualTo("audit");
        assertThat(trace.getUserId()).isEqualTo(9L);
        assertThat(trace.getResourceType()).isEqualTo("USER");
        assertThat(trace.getResourceId()).isEqualTo("7");
        assertThat(trace.getRequestId()).isEqualTo("req-1");
        assertThat(trace.getAfterJson()).isEqualTo(Map.of(
                "sourceAuditId", 101L, "restoredColumns", List.of("status")));
    }

    @Test
    @DisplayName("审计记录不存在：直接 404，不触碰目标表")
    void restoreMissingAuditFails() {
        when(mapper.selectById(404L)).thenReturn(null);

        assertThatThrownBy(() -> service.restore(404L, 9L, "127.0.0.1", "req-2"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("审计记录不存在");

        verify(snapshotService, never()).restore(any(), any(), any());
        verify(mapper, never()).insert(any());
    }

    @Test
    @DisplayName("分页查询：资源维度与 requestId 都会透传给 Mapper")
    void queryPassesFilters() {
        when(mapper.countByModule(any(), any(), any(), any(), any(), any(), any())).thenReturn(3L);
        when(mapper.selectByModule(any(), any(), any(), any(), any(), any(), any(), any(Integer.class), any(Integer.class)))
                .thenReturn(List.of());

        service.count("admin", "UPDATE_STATUS", "USER", "7", null, null, null);
        service.query("admin", "UPDATE_STATUS", "USER", "7", null, null, null, 1, 20);

        verify(mapper).countByModule("admin", "UPDATE_STATUS", "USER", "7", null, null, null);
        verify(mapper).selectByModule("admin", "UPDATE_STATUS", "USER", "7", null, null, null, 0, 20);
    }
}
