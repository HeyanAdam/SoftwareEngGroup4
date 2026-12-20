package com.group4.kaoyan.modules.mockexam.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.mockexam.dto.CreatePaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.PaperDetailVO;
import com.group4.kaoyan.modules.mockexam.dto.PaperListItemVO;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.SubmitPaperResult;
import com.group4.kaoyan.modules.mockexam.service.MockPaperAssembleService;
import com.group4.kaoyan.modules.mockexam.service.MockPaperQueryService;
import com.group4.kaoyan.modules.mockexam.service.MockPaperSubmitService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 模考 Controller（手册 §6.1、§7.1、§8）。
 *
 * <p>权限码：{@code mock:view}（列表、详情、报告）、{@code mock:create}（生成、交卷），
 * V35 已给 STUDENT 落库。资源归属由 Service 按登录态过滤。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MockPaperController {

    private final MockPaperAssembleService assembleService;
    private final MockPaperQueryService queryService;
    private final MockPaperSubmitService submitService;

    /** 生成模拟卷，返回不含答案与解析的试卷详情。 */
    @SaCheckPermission(PermissionConstants.MOCK_CREATE)
    @PostMapping("/mock-papers")
    public R<PaperDetailVO> create(@Valid @RequestBody CreatePaperRequest request) {
        return R.ok(assembleService.assemble(SecurityUtils.currentUserId(), request));
    }

    /** 同步交卷判分，对外状态恒为 SCORED。 */
    @SaCheckPermission(PermissionConstants.MOCK_CREATE)
    @PostMapping("/mock-papers/{paperId}/submit")
    public R<SubmitPaperResult> submit(@PathVariable Long paperId,
                                       @Valid @RequestBody SubmitPaperRequest request) {
        return R.ok(submitService.submit(SecurityUtils.currentUserId(), paperId, request));
    }

    /** 试卷详情；已交卷时同时返回报告。 */
    @SaCheckPermission(PermissionConstants.MOCK_VIEW)
    @GetMapping("/mock-papers/{paperId}")
    public R<PaperDetailVO> detail(@PathVariable Long paperId) {
        return R.ok(queryService.detail(SecurityUtils.currentUserId(), paperId));
    }

    /** 我的模拟卷列表，page 从 1 开始，响应 {items, total}。 */
    @SaCheckPermission(PermissionConstants.MOCK_VIEW)
    @GetMapping("/mock-papers")
    public R<PageResult<PaperListItemVO>> list(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(queryService.page(SecurityUtils.currentUserId(), page, size));
    }
}
