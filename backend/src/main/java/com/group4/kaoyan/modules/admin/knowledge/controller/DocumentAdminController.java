package com.group4.kaoyan.modules.admin.knowledge.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.service.DocumentAdminService;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeService;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 管理端文档与切片接口（契约 11.3、11.4）。
 *
 * <p>上传为 multipart，除 {@code file} 外还接收
 * {@code subject / docType / knowledgePointIds / sourceName / sourceUrl / authority / examYear}。</p>
 */
@RestController
@RequestMapping("/api/v1/admin")
@SaCheckRole(value = {"SYSTEM_ADMIN", "CONTENT_OPERATOR", "DATA_AUDITOR"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class DocumentAdminController {

    private final DocumentAdminService documentAdminService;

    @SaCheckPermission("kb:view")
    @GetMapping("/knowledge-bases/{kbId}/documents")
    public R<R.PageData<DocumentAdminService.DocVO>> list(
            @PathVariable Long kbId,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return R.ok(documentAdminService.list(kbId, page, size));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UPLOAD_DOCUMENT", resourceType = "DOCUMENT")
    @PostMapping("/knowledge-bases/{kbId}/documents")
    public R<DocumentAdminService.DocVO> upload(
            @PathVariable Long kbId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) String docType,
            @RequestParam(required = false) List<Long> knowledgePointIds,
            @RequestParam(required = false) String sourceName,
            @RequestParam(required = false) String sourceUrl,
            @RequestParam(required = false) String authority,
            @RequestParam(required = false) Integer examYear) {
        KnowledgeService.UploadMeta meta = new KnowledgeService.UploadMeta(
                subject, docType, knowledgePointIds, sourceName, sourceUrl, authority, examYear);
        return R.ok(documentAdminService.upload(kbId, file, meta));
    }

    @SaCheckPermission("kb:view")
    @GetMapping("/knowledge-documents/{docId}")
    public R<DocumentAdminService.DocVO> detail(@PathVariable Long docId) {
        return R.ok(documentAdminService.get(docId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UPDATE_DOCUMENT_METADATA", resourceType = "DOCUMENT")
    @PutMapping("/knowledge-documents/{docId}")
    public R<DocumentAdminService.DocVO> updateMeta(@PathVariable Long docId,
                                                    @Valid @RequestBody DocumentAdminService.UpdateReq req) {
        return R.ok(documentAdminService.updateMeta(docId, req));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UPDATE_DOCUMENT_METADATA", resourceType = "DOCUMENT")
    @PutMapping("/knowledge-documents/{docId}/knowledge-points")
    public R<DocumentAdminService.DocVO> bindKnowledgePoints(
            @PathVariable Long docId,
            @Valid @RequestBody DocumentAdminService.BindReq req) {
        return R.ok(documentAdminService.bindKnowledgePoints(docId, req));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "REPARSE_DOCUMENT", resourceType = "DOCUMENT")
    @PostMapping("/knowledge-documents/{docId}/reparse")
    public R<Void> reparse(@PathVariable Long docId) {
        documentAdminService.reparse(docId);
        return R.ok();
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "PUBLISH_DOCUMENT", resourceType = "DOCUMENT")
    @PostMapping("/knowledge-documents/{docId}/publish")
    public R<DocumentAdminService.DocVO> publish(@PathVariable Long docId) {
        return R.ok(documentAdminService.publish(docId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UNPUBLISH_DOCUMENT", resourceType = "DOCUMENT")
    @PostMapping("/knowledge-documents/{docId}/unpublish")
    public R<DocumentAdminService.DocVO> unpublish(@PathVariable Long docId) {
        return R.ok(documentAdminService.unpublish(docId));
    }

    @SaCheckPermission("doc:delete")
    @AuditLog(module = "kb", action = "DELETE_DOCUMENT", resourceType = "DOCUMENT")
    @DeleteMapping("/knowledge-documents/{docId}")
    public R<Void> delete(@PathVariable Long docId) {
        documentAdminService.delete(docId);
        return R.ok();
    }

    @SaCheckPermission("kb:view")
    @GetMapping("/knowledge-documents/{docId}/chunks")
    public R<List<DocumentAdminService.ChunkVO>> chunks(@PathVariable Long docId) {
        return R.ok(documentAdminService.chunks(docId));
    }

    @SaCheckPermission("doc:upload")
    @AuditLog(module = "kb", action = "UPDATE_CHUNK", resourceType = "DOCUMENT_CHUNK")
    @PutMapping("/knowledge-documents/{docId}/chunks/{chunkId}")
    public R<DocumentAdminService.ChunkVO> updateChunk(
            @PathVariable Long docId,
            @PathVariable Long chunkId,
            @Valid @RequestBody DocumentAdminService.ChunkUpdateReq req) {
        return R.ok(documentAdminService.updateChunk(docId, chunkId, req));
    }
}
