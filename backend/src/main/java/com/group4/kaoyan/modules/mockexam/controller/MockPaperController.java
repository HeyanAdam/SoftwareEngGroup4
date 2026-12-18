package com.group4.kaoyan.modules.mockexam.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.mockexam.dto.CreateMockPaperRequest;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperDetail;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperPage;
import com.group4.kaoyan.modules.mockexam.dto.MockPaperReport;
import com.group4.kaoyan.modules.mockexam.dto.SubmitMockPaperRequest;
import com.group4.kaoyan.modules.mockexam.service.MockExamService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 学生模考：组卷、答题、同步交卷和成绩查询。所有数据按当前登录用户隔离。 */
@RestController
@RequestMapping("/api/v1/mock-papers")
@RequiredArgsConstructor
public class MockPaperController {

    private final MockExamService mockExamService;

    @SaCheckPermission(PermissionConstants.MOCK_VIEW)
    @GetMapping
    public R<MockPaperPage> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return R.ok(mockExamService.list(SecurityUtils.currentUserId(), page, size));
    }

    @SaCheckPermission(PermissionConstants.MOCK_CREATE)
    @PostMapping
    public R<MockPaperDetail> create(@RequestBody CreateMockPaperRequest request) {
        return R.ok(mockExamService.create(SecurityUtils.currentUserId(), request));
    }

    @SaCheckPermission(PermissionConstants.MOCK_VIEW)
    @GetMapping("/{paperId}")
    public R<MockPaperDetail> detail(@PathVariable Long paperId) {
        return R.ok(mockExamService.detail(SecurityUtils.currentUserId(), paperId));
    }

    @SaCheckPermission(PermissionConstants.MOCK_VIEW)
    @GetMapping("/{paperId}/report")
    public R<MockPaperReport> report(@PathVariable Long paperId) {
        return R.ok(mockExamService.report(SecurityUtils.currentUserId(), paperId));
    }

    @SaCheckPermission(PermissionConstants.MOCK_CREATE)
    @PostMapping("/{paperId}/submit")
    public R<MockPaperReport> submit(@PathVariable Long paperId,
                                     @RequestBody SubmitMockPaperRequest request) {
        return R.ok(mockExamService.submit(SecurityUtils.currentUserId(), paperId, request));
    }
}
