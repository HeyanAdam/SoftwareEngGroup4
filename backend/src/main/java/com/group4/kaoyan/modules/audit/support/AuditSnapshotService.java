package com.group4.kaoyan.modules.audit.support;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于审计日志的数据恢复（答辩口径：改写前留前像，按日志回滚单行）。
 *
 * <p>设计要点：</p>
 * <ol>
 *   <li><b>白名单表</b>：只有 {@link ResourceTable} 里登记的资源类型能取快照与恢复，
 *       资源类型与表名都在代码里写死，绝不拼接外部传入的表名，避免注入与误删。</li>
 *   <li><b>列级保护</b>：密码、盐、令牌、邮箱、手机号等敏感列既不写进 before_json（防二次泄露），
 *       也不在恢复时回写，避免把脱敏值当成真实值写回库。</li>
 *   <li><b>只恢复单行</b>：恢复语句固定为 {@code UPDATE 表 SET 列... WHERE 主键 = ?}，
 *       影响行数为 0 说明目标行已不存在，直接报错而不是静默成功。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditSnapshotService {

    /** 允许快照与恢复的资源类型 → 表名与主键列。 */
    public enum ResourceTable {
        USER("sys_user", "id"),
        ROLE("sys_role", "id"),
        PERMISSION("sys_permission", "id");

        private final String table;
        private final String idColumn;

        ResourceTable(String table, String idColumn) {
            this.table = table;
            this.idColumn = idColumn;
        }

        public String table() {
            return table;
        }

        public String idColumn() {
            return idColumn;
        }

        public static ResourceTable of(String resourceType) {
            if (resourceType == null || resourceType.isBlank()) {
                return null;
            }
            for (ResourceTable item : values()) {
                if (item.name().equalsIgnoreCase(resourceType.trim())) {
                    return item;
                }
            }
            return null;
        }
    }

    /** 不可入快照、不可回写的列：敏感字段与数据库自维护的时间戳。 */
    private static final Set<String> PROTECTED_COLUMNS = Set.of(
            "id", "password_hash", "password", "salt", "token", "secret",
            "email", "phone", "mobile", "create_time", "update_time"
    );

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 采集单行前像。
     *
     * @return 列名 → 值的快照；资源类型不支持、主键非法或行不存在时返回 null
     */
    public Map<String, Object> snapshot(String resourceType, String resourceId) {
        ResourceTable table = ResourceTable.of(resourceType);
        Long id = parseId(resourceId);
        if (table == null || id == null) {
            return null;
        }
        String sql = "SELECT * FROM " + table.table() + " WHERE " + table.idColumn() + " = ?";
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, id);
            if (rows.isEmpty()) {
                return null;
            }
            Map<String, Object> snapshot = new LinkedHashMap<>();
            rows.get(0).forEach((column, value) -> {
                if (!PROTECTED_COLUMNS.contains(column.toLowerCase())) {
                    snapshot.put(column, value);
                }
            });
            return snapshot.isEmpty() ? null : snapshot;
        } catch (DataAccessException e) {
            log.warn("审计前像采集失败 resourceType={} resourceId={} err={}",
                    resourceType, resourceId, e.getMessage());
            return null;
        }
    }

    /**
     * 按前像恢复单行。
     *
     * @param beforeJson 审计记录里的 before_json（Map 或其 JSON 字符串）
     * @return 实际回写的列名
     * @throws BizException 前像为空、没有可恢复列或目标行已不存在
     */
    public List<String> restore(String resourceType, String resourceId, Object beforeJson) {
        ResourceTable table = ResourceTable.of(resourceType);
        Long id = parseId(resourceId);
        if (table == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该资源类型不支持按日志恢复：" + resourceType);
        }
        if (id == null) {
            throw new BizException(ErrorCode.PARAM_INVALID, "审计记录缺少可定位的资源主键");
        }
        Map<String, Object> before = toMap(beforeJson);
        if (before.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "该条审计没有变更前快照，无法恢复");
        }

        List<String> columns = new ArrayList<>();
        List<Object> args = new ArrayList<>();
        before.forEach((column, value) -> {
            if (!PROTECTED_COLUMNS.contains(column.toLowerCase())) {
                columns.add(column);
                args.add(value);
            }
        });
        if (columns.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "前像中没有可恢复的字段");
        }

        StringBuilder sql = new StringBuilder("UPDATE ").append(table.table()).append(" SET ");
        for (int i = 0; i < columns.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(columns.get(i)).append(" = ?");
        }
        sql.append(" WHERE ").append(table.idColumn()).append(" = ?");
        args.add(id);

        int updated = jdbcTemplate.update(sql.toString(), args.toArray());
        if (updated == 0) {
            throw new BizException(404, "目标行已不存在，无法恢复：" + table.table() + "#" + id);
        }
        log.info("按审计日志恢复数据 table={} id={} columns={}", table.table(), id, columns);
        return columns;
    }

    /** 资源主键必须是正整数：占位符、路径段、查询串都会被挡下。 */
    public static Long parseId(String resourceId) {
        if (resourceId == null || resourceId.isBlank()) {
            return null;
        }
        try {
            long value = Long.parseLong(resourceId.trim());
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** before_json 由 JsonTypeHandler 落库，读出可能是 Map，也可能是 JSON 文本。 */
    private Map<String, Object> toMap(Object beforeJson) {
        if (beforeJson == null) {
            return Map.of();
        }
        if (beforeJson instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> result.put(String.valueOf(key), value));
            return result;
        }
        String json = String.valueOf(beforeJson).trim();
        if (json.isEmpty() || "null".equals(json)) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() { });
            return parsed == null ? Map.of() : parsed;
        } catch (Exception e) {
            throw new BizException(ErrorCode.PARAM_INVALID, "变更前快照不是合法 JSON，无法恢复");
        }
    }

    /** 便于前端与文档展示：当前支持恢复的资源类型。 */
    public static Set<String> supportedResourceTypes() {
        Set<String> types = new LinkedHashSet<>();
        for (ResourceTable item : ResourceTable.values()) {
            types.add(item.name());
        }
        return types;
    }
}
