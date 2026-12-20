package com.group4.kaoyan.modules.noticecalendar.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeDetailVO;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeSaveRequest;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticeAdminSummaryVO;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.service.NoticeAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 后台通知维护与发布（权限 {@code notice:publish}）。
 *
 * <p>STUDENT 调这里必须是 403——这是契约里的越权红线，演示时要专门点一次。</p>
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class NoticeAdminController {

    private final NoticeAdminService noticeAdminService;

    @SaCheckPermission(PermissionConstants.NOTICE_PUBLISH)
    @GetMapping("/notices")
    public R<PageResult<NoticeAdminSummaryVO>> list(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(noticeAdminService.list(category, status, page, size));
    }

    @SaCheckPermission(PermissionConstants.NOTICE_PUBLISH)
    @GetMapping("/notices/{id}")
    public R<NoticeDetailVO> detail(@PathVariable Long id) {
        return R.ok(noticeAdminService.detail(id));
    }

    @SaCheckPermission(PermissionConstants.NOTICE_PUBLISH)
    @PostMapping("/notices")
    public R<Map<String, Long>> create(@Valid @RequestBody NoticeSaveRequest request) {
        return R.ok(Map.of("noticeId", noticeAdminService.create(request, SecurityUtils.currentUserId())));
    }

    @SaCheckPermission(PermissionConstants.NOTICE_PUBLISH)
    @PutMapping("/notices/{id}")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody NoticeSaveRequest request) {
        noticeAdminService.update(id, request);
        return R.ok();
    }

    @SaCheckPermission(PermissionConstants.NOTICE_PUBLISH)
    @PostMapping("/notices/{id}/publish")
    public R<Map<String, Object>> publish(@PathVariable Long id) {
        KaoyanNotice notice = noticeAdminService.publish(id);
        return R.ok(Map.of("noticeId", notice.getId(), "publishStatus", notice.getPublishStatus()));
    }
}
