package com.group4.kaoyan.modules.noticecalendar.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.noticecalendar.dto.CalendarItemVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDetailVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeSummaryVO;
import com.group4.kaoyan.modules.noticecalendar.service.CalendarQueryService;
import com.group4.kaoyan.modules.noticecalendar.service.NoticeQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学生端资讯接口（权限 {@code notice:view}）。
 *
 * <p>分页按本轮新契约：{@code page} 从 1 开始，响应 {@code {items,total}}。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class NoticeController {

    private final CalendarQueryService calendarQueryService;
    private final NoticeQueryService noticeQueryService;

    @SaCheckPermission(PermissionConstants.NOTICE_VIEW)
    @GetMapping("/kaoyan-calendar")
    public R<List<CalendarItemVO>> calendar(@RequestParam(required = false) Integer year) {
        return R.ok(calendarQueryService.list(year));
    }

    @SaCheckPermission(PermissionConstants.NOTICE_VIEW)
    @GetMapping("/notices")
    public R<PageResult<NoticeSummaryVO>> notices(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(noticeQueryService.list(category, page, size));
    }

    @SaCheckPermission(PermissionConstants.NOTICE_VIEW)
    @GetMapping("/notices/{id}")
    public R<NoticeDetailVO> notice(@PathVariable Long id) {
        return R.ok(noticeQueryService.detail(id));
    }
}
