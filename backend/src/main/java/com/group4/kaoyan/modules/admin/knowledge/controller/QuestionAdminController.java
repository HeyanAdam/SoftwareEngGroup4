package com.group4.kaoyan.modules.admin.knowledge.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.service.QuestionAdminService;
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

import java.util.List;

/**
 * 管理端题库接口（契约 11.5）。
 *
 * <p>契约 10 规定题库管理暂时复用 doc:upload / doc:delete 权限，下一次迭代再拆 question:*。</p>
 */
@RestController
@RequestMapping("/api/v1/admin/questions")
@SaCheckRole(value = {"SYSTEM_ADMIN", "CONTENT_OPERATOR", "DATA_AUDITOR"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class QuestionAdminController {

    private final QuestionAdminService questionAdminService;

    public record BatchIdsRequest(
            @NotNull(message = "ID 列表不能为空")
            @Size(min = 1, max = 100, message = "单次批量操作数量必须为 1～100")
            List<@NotNull Long> ids) {
    }

    @SaCheckPermission("kb:view")
    @GetMapping
    public R<R.PageData<QuestionAdminService.QuestionVO>> list(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) String reviewStatus,
            @RequestParam(required = false) String publishStatus) {
        return R.ok(questionAdminService.list(page, size, subject, reviewStatus, publishStatus));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "CREATE_QUESTION", resourceType = "QUESTION")
    @PostMapping
    public R<QuestionAdminService.QuestionVO> create(
            @Valid @RequestBody QuestionAdminService.SaveReq req) {
        return R.ok(questionAdminService.create(req));
    }

    @SaCheckPermission("kb:view")
    @GetMapping("/{questionId}")
    public R<QuestionAdminService.QuestionVO> detail(@PathVariable Long questionId) {
        return R.ok(questionAdminService.get(questionId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UPDATE_QUESTION", resourceType = "QUESTION")
    @PutMapping("/{questionId}")
    public R<QuestionAdminService.QuestionVO> update(@PathVariable Long questionId,
                                                    @Valid @RequestBody QuestionAdminService.SaveReq req) {
        return R.ok(questionAdminService.update(questionId, req));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "IMPORT_QUESTIONS", resourceType = "QUESTION")
    @PostMapping("/import")
    public R<QuestionAdminService.ImportResult> importItems(@RequestBody String body) {
        return R.ok(questionAdminService.importItems(body));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "APPROVE_QUESTION", resourceType = "QUESTION")
    @PostMapping("/{questionId}/approve")
    public R<QuestionAdminService.QuestionVO> approve(@PathVariable Long questionId) {
        return R.ok(questionAdminService.approve(questionId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "BATCH_APPROVE_QUESTION", resourceType = "QUESTION")
    @PostMapping("/batch-approve")
    public R<QuestionAdminService.BatchResult> batchApprove(
            @Valid @RequestBody BatchIdsRequest request) {
        return R.ok(questionAdminService.batchApprove(request == null ? null : request.ids()));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "PUBLISH_QUESTION", resourceType = "QUESTION")
    @PostMapping("/{questionId}/publish")
    public R<QuestionAdminService.QuestionVO> publish(@PathVariable Long questionId) {
        return R.ok(questionAdminService.publish(questionId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "BATCH_PUBLISH_QUESTION", resourceType = "QUESTION")
    @PostMapping("/batch-publish")
    public R<QuestionAdminService.BatchResult> batchPublish(
            @Valid @RequestBody BatchIdsRequest request) {
        return R.ok(questionAdminService.batchPublish(request == null ? null : request.ids()));
    }

    @SaCheckPermission("doc:delete")
    @AuditLog(module = "kb", action = "DELETE_QUESTION", resourceType = "QUESTION")
    @DeleteMapping("/{questionId}")
    public R<Void> delete(@PathVariable Long questionId) {
        questionAdminService.delete(questionId);
        return R.ok();
    }
}
