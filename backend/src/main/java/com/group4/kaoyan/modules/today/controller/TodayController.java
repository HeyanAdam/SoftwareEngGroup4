package com.group4.kaoyan.modules.today.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.today.dto.TodayOverviewVO;
import com.group4.kaoyan.modules.today.service.TodayOverviewService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 今日页 Controller（手册 §8.1）。
 *
 * <p>Controller 只调用聚合 Service，7 个子域逻辑不写在 Controller 里；
 * 不接收任何 userId 参数，用户身份只来自登录态。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TodayController {

    private final TodayOverviewService todayOverviewService;

    @SaCheckPermission(PermissionConstants.TODAY_VIEW)
    @GetMapping("/today/overview")
    public R<TodayOverviewVO> overview() {
        return R.ok(todayOverviewService.overview(SecurityUtils.currentUserId()));
    }
}