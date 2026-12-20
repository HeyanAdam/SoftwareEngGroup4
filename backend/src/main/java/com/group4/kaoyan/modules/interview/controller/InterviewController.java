package com.group4.kaoyan.modules.interview.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.interview.dto.InterviewQuestionView;
import com.group4.kaoyan.modules.interview.dto.SessionCreatedView;
import com.group4.kaoyan.modules.interview.dto.SessionDetailView;
import com.group4.kaoyan.modules.interview.dto.SessionPageView;
import com.group4.kaoyan.modules.interview.dto.SessionStatusView;
import com.group4.kaoyan.modules.interview.service.InterviewQuestionService;
import com.group4.kaoyan.modules.interview.service.InterviewSessionService;
import com.group4.kaoyan.platform.idempotency.Idempotent;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 复试训练接口（契约冻结，路径前缀 /api/v1）：
 *
 * <ul>
 *   <li>{@code GET  /interview/questions?subject=&category=} 题库（只 PUBLISHED，不含 reference_points）</li>
 *   <li>{@code POST /interview/sessions} 创建会话（Idempotency-Key）</li>
 *   <li>{@code POST /interview/sessions/{id}/media} 绑定作答媒体</li>
 *   <li>{@code POST /interview/sessions/{id}/analyze} 发起分析（重复发起幂等返回）</li>
 *   <li>{@code GET  /interview/sessions/{id}} 会话详情（FINISHED 附报告，FAILED 附原因）</li>
 *   <li>{@code GET  /interview/sessions?page=&size=} 本人会话分页 {items,total}</li>
 * </ul>
 *
 * <p>归属校验在 Service 内完成：不存在 404、非本人 403；分析失败体现在
 * {@code data.status=FAILED}，不把业务失败包装成 HTTP 500。</p>
 */
@RestController
@RequestMapping("/api/v1/interview")
@RequiredArgsConstructor
public class InterviewController {

    private final InterviewQuestionService questionService;
    private final InterviewSessionService sessionService;

    public record CreateSessionReq(
            @NotNull(message = "面试题 ID 不能为空")
            Long questionId) {
    }

    public record BindMediaReq(
            @NotNull(message = "音频文件 ID 不能为空")
            Long fileId,
            @Min(value = 0, message = "录音时长不能为负数")
            @Max(value = 14400, message = "录音时长不能超过 4 小时")
            Integer durationSeconds) {
    }

    @SaCheckPermission(PermissionConstants.INTERVIEW_VIEW)
    @GetMapping("/questions")
    public R<List<InterviewQuestionView>> questions(@RequestParam(required = false) String subject,
                                                    @RequestParam(required = false) String category) {
        return R.ok(questionService.listPublished(subject, category));
    }

    @Idempotent
    @SaCheckPermission(PermissionConstants.INTERVIEW_CREATE)
    @AuditLog(module = "interview", action = "CREATE_SESSION", resourceType = "INTERVIEW_SESSION")
    @PostMapping("/sessions")
    public R<SessionCreatedView> createSession(@Valid @RequestBody CreateSessionReq req) {
        if (req == null) {
            throw new BizException(400, "请求体不能为空");
        }
        return R.ok(sessionService.create(StpUtil.getLoginIdAsLong(), req.questionId()));
    }

    @SaCheckPermission(PermissionConstants.INTERVIEW_CREATE)
    @AuditLog(module = "interview", action = "BIND_MEDIA", resourceType = "INTERVIEW_SESSION")
    @PostMapping("/sessions/{id}/media")
    public R<SessionStatusView> bindMedia(@PathVariable Long id, @Valid @RequestBody BindMediaReq req) {
        if (req == null) {
            throw new BizException(400, "请求体不能为空");
        }
        return R.ok(sessionService.bindMedia(StpUtil.getLoginIdAsLong(), id,
                req.fileId(), req.durationSeconds()));
    }

    @Idempotent
    @SaCheckPermission(PermissionConstants.INTERVIEW_CREATE)
    @AuditLog(module = "interview", action = "ANALYZE", resourceType = "INTERVIEW_SESSION")
    @PostMapping("/sessions/{id}/analyze")
    public R<SessionStatusView> analyze(@PathVariable Long id) {
        return R.ok(sessionService.analyze(StpUtil.getLoginIdAsLong(), id));
    }

    @SaCheckPermission(PermissionConstants.INTERVIEW_VIEW)
    @GetMapping("/sessions/{id}")
    public R<SessionDetailView> detail(@PathVariable Long id) {
        return R.ok(sessionService.detail(StpUtil.getLoginIdAsLong(), id));
    }

    @SaCheckPermission(PermissionConstants.INTERVIEW_VIEW)
    @GetMapping("/sessions")
    public R<SessionPageView> list(@RequestParam(required = false) Integer page,
                                   @RequestParam(required = false) Integer size) {
        return R.ok(sessionService.list(StpUtil.getLoginIdAsLong(), page, size));
    }
}
