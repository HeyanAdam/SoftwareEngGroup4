package com.group4.kaoyan.modules.today.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.today.dto.PageResult;
import com.group4.kaoyan.modules.today.dto.WeakKnowledgePointVO;
import com.group4.kaoyan.modules.today.service.KnowledgeStateQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识点掌握度 Controller（手册 §5.1）。
 *
 * <p>只接收查询参数；userId 一律从 Sa-Token 登录态取，请求里出现的 userId 不参与查询。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class KnowledgeStateController {

    private final KnowledgeStateQueryService knowledgeStateQueryService;

    @SaCheckPermission(PermissionConstants.KNOWLEDGE_STATE_VIEW)
    @GetMapping("/knowledge-states")
    public R<PageResult<WeakKnowledgePointVO>> list(
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) Boolean weakOnly,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(knowledgeStateQueryService.page(
                SecurityUtils.currentUserId(), subject, weakOnly, page, size));
    }
}