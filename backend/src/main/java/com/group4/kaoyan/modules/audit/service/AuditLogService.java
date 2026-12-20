package com.group4.kaoyan.modules.audit.service;

import com.group4.kaoyan.modules.audit.entity.AuditLogRecord;
import com.group4.kaoyan.modules.audit.mapper.AuditLogMapper;
import com.group4.kaoyan.modules.audit.support.AuditSnapshotService;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.mybatis.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 审计落库。异步 + 独立事务：主流程失败回滚不影响审计，审计失败也不回滚业务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogMapper auditLogMapper;
    private final AuditSnapshotService auditSnapshotService;

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void save(AuditLogRecord record) {
        try {
            if (record.getCreateTime() == null) {
                record.setCreateTime(LocalDateTime.now());
            }
            auditLogMapper.insert(record);
        } catch (Exception e) {
            log.warn("写入审计日志失败，已忽略：{}", e.getMessage());
        }
    }

    public List<AuditLogRecord> query(String module, String action,
                                      LocalDateTime from, LocalDateTime to,
                                      long pageNum, long pageSize) {
        return query(module, action, null, null, null, from, to, pageNum, pageSize);
    }

    /**
     * 条件分页查询。resourceType / resourceId / requestId 是「定位某条业务记录的全部操作」
     * 与「按 requestId 把审计记录对到文本日志」的检索维度。
     */
    public List<AuditLogRecord> query(String module, String action,
                                      String resourceType, String resourceId, String requestId,
                                      LocalDateTime from, LocalDateTime to,
                                      long pageNum, long pageSize) {
        PageQuery page = PageQuery.of(pageNum, pageSize);
        return auditLogMapper.selectByModule(module, action, resourceType, resourceId, requestId,
                from, to, page.getOffset(), page.getLimit());
    }

    public long count(String module, String action, LocalDateTime from, LocalDateTime to) {
        return count(module, action, null, null, null, from, to);
    }

    public long count(String module, String action,
                      String resourceType, String resourceId, String requestId,
                      LocalDateTime from, LocalDateTime to) {
        return auditLogMapper.countByModule(module, action, resourceType, resourceId, requestId, from, to);
    }

    public AuditLogRecord findById(Long id) {
        return id == null ? null : auditLogMapper.selectById(id);
    }

    /**
     * 按日志恢复的结果：回滚了哪张资源、哪一行、哪些列。
     *
     * <p>由 {@link #restore} 直接返回，调用方不必再按 id 查一次审计记录。</p>
     */
    public record RestoreOutcome(String resourceType, String resourceId, List<String> restoredColumns) {
    }

    /**
     * 按一条审计记录的 before_json 恢复目标行，并再写一条恢复审计。
     *
     * <p>恢复本身也是高危写操作，必须留痕：新记录的 action 为 RESTORE_BY_LOG，
     * after_json 记录实际回写的列，便于二次追溯「谁在什么时候按哪条日志回滚了什么」。</p>
     *
     * @return 恢复结果（资源定位信息与实际回写的列名）
     */
    @Transactional(rollbackFor = Exception.class)
    public RestoreOutcome restore(Long auditId, Long operatorId, String operatorIp, String requestId) {
        AuditLogRecord source = findById(auditId);
        if (source == null) {
            throw new BizException(404, "审计记录不存在：" + auditId);
        }
        List<String> restored = auditSnapshotService.restore(
                source.getResourceType(), source.getResourceId(), source.getBeforeJson());

        AuditLogRecord trace = new AuditLogRecord();
        trace.setUserId(operatorId);
        trace.setModule("audit");
        trace.setAction("RESTORE_BY_LOG");
        trace.setResourceType(source.getResourceType());
        trace.setResourceId(source.getResourceId());
        trace.setRequestId(requestId);
        trace.setIpAddress(operatorIp);
        trace.setAfterJson(Map.of(
                "sourceAuditId", auditId,
                "restoredColumns", restored
        ));
        trace.setCreateTime(LocalDateTime.now());
        auditLogMapper.insert(trace);
        return new RestoreOutcome(source.getResourceType(), source.getResourceId(), restored);
    }
}
