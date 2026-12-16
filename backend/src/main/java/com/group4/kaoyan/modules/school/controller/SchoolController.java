package com.group4.kaoyan.modules.school.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.common.web.PageResult;
import com.group4.kaoyan.modules.school.dto.MajorCompareVO;
import com.group4.kaoyan.modules.school.dto.SchoolDetailVO;
import com.group4.kaoyan.modules.school.dto.SchoolEvaluationVO;
import com.group4.kaoyan.modules.school.dto.SchoolMajorVO;
import com.group4.kaoyan.modules.school.dto.SchoolSummaryVO;
import com.group4.kaoyan.modules.school.dto.TrendPointVO;
import com.group4.kaoyan.modules.school.service.SchoolEvaluationService;
import com.group4.kaoyan.modules.school.service.SchoolQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 学生端择校接口（权限 {@code school:view}）。
 *
 * <p>契约 §6.3：列表走现有 ES（docType=school），详情含 majors 与近三年统计，
 * compare 按传入顺序返回，trend 返回年份升序数组，evaluation 固定带
 * 「规则评估，非上岸概率」。</p>
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SchoolController {

    private final SchoolQueryService schoolQueryService;
    private final SchoolEvaluationService schoolEvaluationService;

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/schools")
    public R<PageResult<SchoolSummaryVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) String level,
            @RequestParam(required = false) String majorName,
            @RequestParam(required = false) Integer minScore,
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer size) {
        return R.ok(schoolQueryService.search(keyword, province, level, majorName, minScore, page, size));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/schools/compare")
    public R<List<MajorCompareVO>> compare(@RequestParam List<Long> schoolMajorIds) {
        return R.ok(schoolQueryService.compare(schoolMajorIds));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/schools/{schoolId}")
    public R<SchoolDetailVO> detail(@PathVariable Long schoolId) {
        return R.ok(schoolQueryService.detail(schoolId));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/school-majors/{schoolMajorId}")
    public R<SchoolMajorVO> majorDetail(@PathVariable Long schoolMajorId) {
        return R.ok(schoolQueryService.majorDetail(schoolMajorId));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/school-majors/{schoolMajorId}/trend")
    public R<List<TrendPointVO>> trend(@PathVariable Long schoolMajorId,
                                       @RequestParam(required = false, defaultValue = "3") Integer years) {
        return R.ok(schoolQueryService.trend(schoolMajorId, years));
    }

    @SaCheckPermission(PermissionConstants.SCHOOL_VIEW)
    @GetMapping("/school-majors/{schoolMajorId}/evaluation")
    public R<SchoolEvaluationVO> evaluation(@PathVariable Long schoolMajorId) {
        return R.ok(schoolEvaluationService.evaluate(schoolMajorId, SecurityUtils.currentUserId()));
    }
}
