// [精读] 所属任务：文件分片与断点续传（后端 HTTP 接口层）。
// [精读] 文件定位：/api/v1/files 全部 HTTP 入口，只做鉴权/限流/审计/参数绑定，业务全部委托 FileService；当前登录人一律取 Sa-Token 登录态，不接受前端传 userId。
// [精读] 接口分组：小文件 POST /files、POST /files/upload；分片 POST /upload-sessions（@Idempotent）→ GET /upload-sessions/{id} 查已传/缺片 → PUT /upload-sessions/{id}/parts/{n}（表单字段 part，请求头 X-Part-Hash）→ POST /upload-sessions/{id}/complete?scene= → DELETE /upload-sessions/{id}；列表/详情/预签名下载/删除。
// [精读] 答辩要点：初始化会话带幂等键防重试重复建会话；上传限流 20 次/分钟、批量 10 次/分钟；下载只返回 60 分钟有效预签名 URL，不暴露 MinIO 内部地址。
package com.group4.kaoyan.modules.file.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.web.RequestContext;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.platform.security.ratelimit.RateLimit;
import com.group4.kaoyan.modules.file.entity.FileObject;
import com.group4.kaoyan.modules.file.entity.FileUploadSession;
import com.group4.kaoyan.modules.file.service.FileService;
import com.group4.kaoyan.platform.idempotency.Idempotent;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 文件接口，对齐《接口设计文档 V1.1》第 10 章。
 * 归属用户一律取登录态，不接受前端传 userId。
 */
@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
public class FileController {

    private final FileService fileService;

    public record InitSessionReq(
            @NotBlank(message = "文件名不能为空")
            @Size(max = 255, message = "文件名不能超过 255 位")
            String filename,
            @NotNull(message = "文件大小不能为空")
            @Positive(message = "文件大小必须大于 0")
            Long fileSize,
            @Size(max = 128, message = "Content-Type 不能超过 128 位")
            String contentType,
            @Positive(message = "分片大小必须大于 0")
            Integer partSize,
            @Size(max = 128, message = "文件哈希不能超过 128 位")
            String fileHash,
            @Size(max = 32, message = "文件场景不能超过 32 位")
            String scene) {
    }

    public record IdsReq(
            @NotNull(message = "文件 ID 列表不能为空")
            @Size(max = 100, message = "单次最多处理 100 个文件")
            List<@NotNull Long> fileIds) {
    }

    // ============ 小文件 ============

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "UPLOAD", resourceType = "FILE")
    // 单次上传要落盘 + 做魔数/宏/压缩炸弹/杀毒校验，单次成本高 → 每人每分钟 20 次
    @RateLimit(key = "file-upload", limit = 20, windowSeconds = 60)
    @PostMapping
    public R<FileObject> upload(@RequestParam("file") MultipartFile file,
                                @RequestParam(defaultValue = "STUDY_MATERIAL") String scene) {
        return R.ok(fileService.upload(userId(), scene, file));
    }

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "UPLOAD_BATCH", resourceType = "FILE")
    // 批量上传一次最多 N 个文件 → 更严，每人每分钟 10 次
    @RateLimit(key = "file-upload-batch", limit = 10, windowSeconds = 60)
    @PostMapping("/upload")
    public R<List<FileObject>> uploadBatch(@RequestPart("files") MultipartFile[] files,
                                           @RequestParam(defaultValue = "STUDY_MATERIAL") String scene) {
        return R.ok(fileService.uploadBatch(userId(), scene, files));
    }

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @PostMapping("/batch")
    public R<List<FileObject>> batch(@Valid @RequestBody IdsReq req) {
        return R.ok(fileService.batch(userId(), req.fileIds()));
    }

    // ============ 分片 ============

    // [精读] @Idempotent 只放在初始化会话：网络超时重试复用同一 Idempotency-Key，不会建出多个会话；单分片 PUT 本身按 (sessionId, partNumber) upsert 幂等，所以不额外加幂等注解。
    @Idempotent
    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "INIT_UPLOAD_SESSION", resourceType = "FILE")
    @PostMapping("/upload-sessions")
    public R<FileUploadSession> initSession(@Valid @RequestBody InitSessionReq req) {
        return R.ok(fileService.initSession(userId(), new FileService.InitSessionCommand(
                req.filename(), req.fileSize() == null ? 0 : req.fileSize(),
                req.contentType(), req.partSize(), req.fileHash(), req.scene())));
    }

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @GetMapping("/upload-sessions/{sessionId}")
    public R<FileUploadSession> session(@PathVariable Long sessionId) {
        return R.ok(fileService.getSession(userId(), sessionId));
    }

    // [精读] 分片上传协议：表单字段名必须是 part；分片哈希走可选请求头 X-Part-Hash（超过 64 字符截断），这里只透传、不参与校验；返回值是更新后的会话（含 uploadedParts/missingParts），前端据此继续补片。
    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "UPLOAD_PART", resourceType = "FILE")
    @PutMapping("/upload-sessions/{sessionId}/parts/{partNumber}")
    public R<FileUploadSession> uploadPart(@PathVariable Long sessionId,
                                           @PathVariable Integer partNumber,
                                           @RequestPart("part") MultipartFile part,
                                           @RequestHeader(value = "X-Part-Hash", required = false) String partHash) {
        return R.ok(fileService.uploadPart(userId(), sessionId, partNumber, part,
                RequestContext.truncate(partHash, 64)));
    }

    // [精读] 合并接口的 scene 是 query 参数（不是 body）：FileService 用它生成正式对象键与文件记录；重复调用是幂等的，会返回同一个 FileObject。
    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "COMPLETE_UPLOAD_SESSION", resourceType = "FILE")
    @PostMapping("/upload-sessions/{sessionId}/complete")
    public R<FileObject> complete(@PathVariable Long sessionId,
                                  @RequestParam(defaultValue = "STUDY_MATERIAL") String scene) {
        return R.ok(fileService.complete(userId(), sessionId, scene));
    }

    @SaCheckPermission(PermissionConstants.FILE_UPLOAD)
    @AuditLog(module = "file", action = "CANCEL_UPLOAD_SESSION", resourceType = "FILE")
    @DeleteMapping("/upload-sessions/{sessionId}")
    public R<Void> cancel(@PathVariable Long sessionId) {
        fileService.cancelSession(userId(), sessionId);
        return R.ok();
    }

    // ============ 列表 / 下载 / 删除 ============

    @SaCheckPermission(PermissionConstants.FILE_VIEW)
    @GetMapping
    public R<R.PageData<FileObject>> list(@RequestParam(required = false) String scene,
                                          @RequestParam(defaultValue = "1") long page,
                                          @RequestParam(defaultValue = "10") long size) {
        return R.ok(fileService.list(userId(), scene, page, size));
    }

    @SaCheckPermission(PermissionConstants.FILE_VIEW)
    @GetMapping("/{fileId}")
    public R<FileObject> detail(@PathVariable Long fileId) {
        return R.ok(fileService.getOwned(userId(), fileId));
    }

    /** 返回 60 分钟有效的预签名下载地址，不暴露 MinIO 内部地址与错误。 */
    @SaCheckPermission(PermissionConstants.FILE_DOWNLOAD)
    @GetMapping("/{fileId}/content")
    public R<Map<String, Object>> content(@PathVariable Long fileId) {
        return R.ok(Map.of(
                "url", fileService.downloadUrl(userId(), fileId),
                "expiresInMinutes", 60));
    }

    @SaCheckPermission(PermissionConstants.FILE_DELETE)
    @AuditLog(module = "file", action = "DELETE", resourceType = "FILE")
    @DeleteMapping("/{fileId}")
    public R<Void> delete(@PathVariable Long fileId) {
        fileService.delete(userId(), fileId);
        return R.ok();
    }

    private Long userId() {
        return StpUtil.getLoginIdAsLong();
    }
}
