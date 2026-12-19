package com.group4.kaoyan.modules.school.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.school.dto.AdmissionStatSaveRequest;
import com.group4.kaoyan.modules.school.dto.SchoolMajorSaveRequest;
import com.group4.kaoyan.modules.school.dto.SchoolSaveRequest;
import com.group4.kaoyan.modules.school.service.SchoolAdminService;
import com.group4.kaoyan.modules.school.service.SchoolSearchIndexService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 后台院校维护（权限 {@code school:manage}）。
 *
 * <p>学生账号调这里必须 403；每次写入都会顺带同步 ES 里的院校文档，
 * 避免「后台改了、搜索还是旧的」。</p>
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class SchoolAdminController {

    private final SchoolAdminService schoolAdminService;
    private final SchoolSearchIndexService searchIndexService;

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PostMapping("/schools")
    public R<Map<String, Long>> create(@Valid @RequestBody SchoolSaveRequest request) {
        return R.ok(Map.of("schoolId", schoolAdminService.createSchool(request)));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PutMapping("/schools/{schoolId}")
    public R<Void> update(@PathVariable Long schoolId, @Valid @RequestBody SchoolSaveRequest request) {
        schoolAdminService.updateSchool(schoolId, request);
        return R.ok();
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PostMapping("/schools/{schoolId}/majors")
    public R<Map<String, Long>> createMajor(@PathVariable Long schoolId,
                                            @Valid @RequestBody SchoolMajorSaveRequest request) {
        return R.ok(Map.of("schoolMajorId", schoolAdminService.createMajor(schoolId, request)));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PutMapping("/school-majors/{schoolMajorId}")
    public R<Void> updateMajor(@PathVariable Long schoolMajorId,
                               @Valid @RequestBody SchoolMajorSaveRequest request) {
        schoolAdminService.updateMajor(schoolMajorId, request);
        return R.ok();
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PutMapping("/school-majors/{schoolMajorId}/stats/{year}")
    public R<Void> upsertStat(@PathVariable Long schoolMajorId, @PathVariable Integer year,
                              @Valid @RequestBody AdmissionStatSaveRequest request) {
        schoolAdminService.upsertStat(schoolMajorId, year, request);
        return R.ok();
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_MANAGE)
    @PostMapping("/schools/reindex")
    public R<Map<String, Integer>> reindex() {
        return R.ok(Map.of("indexedCount", searchIndexService.indexAll()));
    }
}
