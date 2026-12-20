package com.group4.kaoyan.modules.admin.knowledge.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgeBaseAdminService;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端知识库接口（契约 11.1、11.6）。
 *
 * <p>基础路径 {@code /api/v1/admin}；权限：查看 kb:view、新建 kb:create、
 * 删除 kb:delete、重建向量 admin:vector:manage；写操作全部挂审计。</p>
 */
@RestController
@RequestMapping("/api/v1/admin/knowledge-bases")
@SaCheckRole(value = {"SYSTEM_ADMIN", "CONTENT_OPERATOR", "DATA_AUDITOR"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class KbAdminController {

    private final KnowledgeBaseAdminService kbAdminService;

    @SaCheckPermission("kb:view")
    @GetMapping
    public R<R.PageData<KnowledgeBaseAdminService.KbVO>> list(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return R.ok(kbAdminService.list(page, size));
    }

    @SaCheckPermission("kb:create")
    @AuditLog(module = "kb", action = "CREATE_KB", resourceType = "KNOWLEDGE_BASE")
    @PostMapping
    public R<KnowledgeBaseAdminService.KbVO> create(
            @Valid @RequestBody KnowledgeBaseAdminService.CreateReq req) {
        return R.ok(kbAdminService.create(req));
    }

    @SaCheckPermission("kb:view")
    @GetMapping("/{kbId}")
    public R<KnowledgeBaseAdminService.KbVO> detail(@PathVariable Long kbId) {
        return R.ok(kbAdminService.get(kbId));
    }

    @SaCheckPermission("kb:create")
    @AuditLog(module = "kb", action = "UPDATE_KB", resourceType = "KNOWLEDGE_BASE")
    @PutMapping("/{kbId}")
    public R<KnowledgeBaseAdminService.KbVO> update(@PathVariable Long kbId,
                                                    @Valid @RequestBody KnowledgeBaseAdminService.UpdateReq req) {
        return R.ok(kbAdminService.update(kbId, req));
    }

    @SaCheckPermission("kb:delete")
    @AuditLog(module = "kb", action = "DELETE_KB", resourceType = "KNOWLEDGE_BASE")
    @DeleteMapping("/{kbId}")
    public R<Void> delete(@PathVariable Long kbId) {
        kbAdminService.delete(kbId);
        return R.ok();
    }

    @SaCheckPermission("admin:vector:manage")
    @AuditLog(module = "kb", action = "REBUILD_VECTORS", resourceType = "KNOWLEDGE_BASE")
    @PostMapping("/{kbId}/rebuild-vectors")
    public R<KnowledgeBaseAdminService.RebuildResp> rebuildVectors(@PathVariable Long kbId) {
        return R.ok(kbAdminService.rebuildVectors(kbId));
    }

    @SaCheckPermission("kb:view")
    @PostMapping("/{kbId}/retrieval-test")
    public R<KnowledgeBaseAdminService.RetrievalTestResp> retrievalTest(
            @PathVariable Long kbId,
            @Valid @RequestBody KnowledgeBaseAdminService.RetrievalTestReq req) {
        return R.ok(kbAdminService.retrievalTest(kbId, req));
    }
}
