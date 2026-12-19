package com.group4.kaoyan.modules.admin.knowledge.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgePointAdminService;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 管理端知识点接口（契约 11.2）。
 *
 * <p>{@code GET ?subject=数学一&tree=true} 返回树；{@code tree=false} 返回扁平列表。
 * 导入支持 JSON 数组或 YAML 清单，返回 created / updated / skipped / errors。</p>
 */
@RestController
@RequestMapping("/api/v1/admin/knowledge-points")
@SaCheckRole(value = {"SYSTEM_ADMIN", "CONTENT_OPERATOR", "DATA_AUDITOR"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class KnowledgePointAdminController {

    private final KnowledgePointAdminService knowledgePointAdminService;

    @SaCheckPermission("kb:view")
    @GetMapping
    public R<List<KnowledgePointAdminService.KpVO>> list(
            @RequestParam(required = false) String subject,
            @RequestParam(defaultValue = "true") boolean tree) {
        return R.ok(knowledgePointAdminService.list(subject, tree));
    }

    @SaCheckPermission("kb:view")
    @GetMapping("/{id}")
    public R<KnowledgePointAdminService.KpVO> detail(@PathVariable Long id) {
        return R.ok(knowledgePointAdminService.get(id));
    }

    @SaCheckPermission("kb:create")
    @AuditLog(module = "kb", action = "CREATE_KNOWLEDGE_POINT", resourceType = "KNOWLEDGE_POINT")
    @PostMapping
    public R<KnowledgePointAdminService.KpVO> create(
            @Valid @RequestBody KnowledgePointAdminService.CreateReq req) {
        return R.ok(knowledgePointAdminService.create(req));
    }

    /** code 是稳定 ID，只能改名称、父子关系和展示字段 */
    @SaCheckPermission("kb:create")
    @AuditLog(module = "kb", action = "UPDATE_KNOWLEDGE_POINT", resourceType = "KNOWLEDGE_POINT")
    @PutMapping("/{id}")
    public R<KnowledgePointAdminService.KpVO> update(@PathVariable Long id,
                                                    @Valid @RequestBody KnowledgePointAdminService.UpdateReq req) {
        return R.ok(knowledgePointAdminService.update(id, req));
    }

    @SaCheckPermission("kb:create")
    @AuditLog(module = "kb", action = "IMPORT_KNOWLEDGE_POINTS", resourceType = "KNOWLEDGE_POINT")
    @PostMapping("/import")
    public R<KnowledgePointAdminService.ImportResult> importItems(@RequestBody String body) {
        return R.ok(knowledgePointAdminService.importItems(body));
    }
}
