package com.group4.kaoyan.modules.imagequestion.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.imagequestion.dto.ImageQuestionTaskView;
import com.group4.kaoyan.modules.imagequestion.service.ImageQuestionTaskService;
import com.group4.kaoyan.platform.idempotency.Idempotent;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 拍照搜题识别任务接口（契约冻结）。
 *
 * <ul>
 *   <li>{@code POST   /api/v1/image-question-tasks} 创建，带 Idempotency-Key</li>
 *   <li>{@code GET    /api/v1/image-question-tasks/{taskId}} 查询</li>
 *   <li>{@code POST   .../{taskId}/retry} 失败重试</li>
 *   <li>{@code POST   .../{taskId}/cancel} 取消</li>
 * </ul>
 *
 * <p>查询本身成功即返回 code=0，识别失败体现在 {@code data.status=FAILED}，
 * 不把业务失败包装成 HTTP 500。归属校验在 Service 内完成，越权一律 404。</p>
 */
@RestController
@RequestMapping("/api/v1/image-question-tasks")
@RequiredArgsConstructor
public class ImageQuestionTaskController {

    private final ImageQuestionTaskService taskService;

    public record CreateReq(
            @NotNull(message = "文件 ID 不能为空")
            Long fileId,
            @Size(max = 2000, message = "补充题目不能超过 2000 字")
            String extraQuestion) {
    }

    public record CreatedResp(Long taskId, String status) {
    }

    @Idempotent
    @SaCheckPermission("file:upload")
    @AuditLog(module = "image-question", action = "CREATE_TASK", resourceType = "ASYNC_TASK")
    @PostMapping
    public R<CreatedResp> create(@Valid @RequestBody CreateReq req) {
        if (req == null) {
            throw new com.group4.kaoyan.common.BizException(400, "请求体不能为空");
        }
        ImageQuestionTaskService.Created created = taskService.create(
                StpUtil.getLoginIdAsLong(), req.fileId(), req.extraQuestion());
        return R.ok(new CreatedResp(created.taskId(), created.status()));
    }

    @SaCheckPermission("file:upload")
    @GetMapping("/{taskId}")
    public R<ImageQuestionTaskView> get(@PathVariable Long taskId) {
        return R.ok(taskService.get(StpUtil.getLoginIdAsLong(), taskId));
    }

    @SaCheckPermission("file:upload")
    @AuditLog(module = "image-question", action = "RETRY_TASK", resourceType = "ASYNC_TASK")
    @PostMapping("/{taskId}/retry")
    public R<CreatedResp> retry(@PathVariable Long taskId) {
        ImageQuestionTaskService.Created created =
                taskService.retry(StpUtil.getLoginIdAsLong(), taskId);
        return R.ok(new CreatedResp(created.taskId(), created.status()));
    }

    @SaCheckPermission("file:upload")
    @AuditLog(module = "image-question", action = "CANCEL_TASK", resourceType = "ASYNC_TASK")
    @PostMapping("/{taskId}/cancel")
    public R<Void> cancel(@PathVariable Long taskId) {
        taskService.cancel(StpUtil.getLoginIdAsLong(), taskId);
        return R.ok();
    }
}
