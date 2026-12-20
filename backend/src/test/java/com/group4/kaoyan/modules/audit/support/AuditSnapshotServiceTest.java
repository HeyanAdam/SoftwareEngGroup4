package com.group4.kaoyan.modules.audit.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 审计前像采集与按日志恢复的单元测试。 */
class AuditSnapshotServiceTest {

    private JdbcTemplate jdbcTemplate;
    private AuditSnapshotService service;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        service = new AuditSnapshotService(jdbcTemplate, new ObjectMapper());
    }

    @Test
    @DisplayName("采前像：过滤敏感列，只保留可回滚字段")
    void snapshotFiltersProtectedColumns() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 7L);
        row.put("username", "student01");
        row.put("password_hash", "$2a$10$xxx");
        row.put("email", "a***@example.com");
        row.put("status", 1);
        row.put("create_time", "2026-12-01 10:00:00");
        when(jdbcTemplate.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(row));

        Map<String, Object> snapshot = service.snapshot("USER", "7");

        assertThat(snapshot).containsOnlyKeys("username", "status");
        assertThat(snapshot).containsEntry("username", "student01");
        verify(jdbcTemplate).queryForList(endsWith("sys_user WHERE id = ?"), any(Object[].class));
    }

    @Test
    @DisplayName("采前像：资源类型不在白名单或主键非法时返回 null，不查库")
    void snapshotRejectsUnknownResourceAndBadId() {
        assertThat(service.snapshot("PAPER", "1")).isNull();
        assertThat(service.snapshot("USER", "abc")).isNull();
        assertThat(service.snapshot("USER", null)).isNull();
        verify(jdbcTemplate, never()).queryForList(anyString(), any(Object[].class));
    }

    @Test
    @DisplayName("恢复：按主键回写前像中的非敏感列，返回实际回写的列名")
    void restoreWritesSnapshotColumns() {
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("username", "student01");
        before.put("status", 1);
        before.put("email", "a***@example.com");
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);

        List<String> columns = service.restore("USER", "7", before);

        assertThat(columns).containsExactly("username", "status");
    }

    @Test
    @DisplayName("恢复：before_json 是 JSON 文本时同样可用")
    void restoreAcceptsJsonText() {
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(1);
        List<String> columns = service.restore("ROLE", "3", "{\"role_name\":\"内容运营\",\"status\":1}");
        assertThat(columns).containsExactly("role_name", "status");
    }

    @Test
    @DisplayName("恢复：没有前像、前像为空或目标行已删除时抛业务异常")
    void restoreFailsFast() {
        assertThatThrownBy(() -> service.restore("USER", "7", null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("变更前快照");
        assertThatThrownBy(() -> service.restore("USER", "7", "{}"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("变更前快照");
        assertThatThrownBy(() -> service.restore("PAPER", "7", Map.of("status", 1)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不支持按日志恢复");
        assertThatThrownBy(() -> service.restore("USER", "x", Map.of("status", 1)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("主键");
        when(jdbcTemplate.update(anyString(), any(Object[].class))).thenReturn(0);
        assertThatThrownBy(() -> service.restore("USER", "7", Map.of("status", 1)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("已不存在");
    }
}
