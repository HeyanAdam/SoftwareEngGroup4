// [精读] 所属任务：AI 数字人（后端接口层）。
// [精读] 文件定位：/api/v1/persona 下 5 个接口，只收参数、校验权限、取 SecurityUtils.currentUserId() 调 Service，不写 SQL、不拼文案、不算连签。
// [精读] 接口清单：GET /settings（读，无记录返回默认值）| PUT /settings（PERSONA_UPDATE，空字段沿用原值）| GET /overview（页面唯一总请求：设置+问候+打卡+今日任务）| PUT /checkins/today（当天 upsert，天然幂等不用 Idempotency-Key）| GET /checkins（日历，缺省 30 天、最长 92 天）。
// [精读] 易混：读接口要 persona:view，写接口要 persona:update；userId 永远取自登录态，不接受前端传；body 标 required=false 表示空 body 也走 Service 默认值逻辑，不是缺参数报错。
package com.group4.kaoyan.modules.persona.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.persona.dto.CheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.CheckinVO;
import com.group4.kaoyan.modules.persona.dto.CheckinWriteRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsDTO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.service.PersonaCheckinService;
import com.group4.kaoyan.modules.persona.service.PersonaOverviewService;
import com.group4.kaoyan.modules.persona.service.PersonaSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 数字人 Controller，契约 §7。
 *
 * <p>统一前缀 /api/v1/persona，所有接口只操作当前登录用户，前端不能传 userId。
 * Controller 只做参数接收、权限校验和调用 Service，不写 SQL、不拼问候语、不算连续天数。</p>
 *
 * <p>打卡用 PUT：同一天重复提交是 upsert，天然幂等，不再依赖 Idempotency-Key。</p>
 */
@RestController
@RequestMapping("/api/v1/persona")
@RequiredArgsConstructor
public class PersonaController {

    private final PersonaSettingsService settingsService;
    private final PersonaCheckinService checkinService;
    private final PersonaOverviewService overviewService;

    /** 获取数字人设置，没有记录返回默认值 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/settings")
    public R<PersonaSettingsVO> getSettings() {
        return R.ok(settingsService.getSettings(SecurityUtils.currentUserId()));
    }

    /** 保存数字人设置，未传字段沿用原值 */
    @SaCheckPermission(PermissionConstants.PERSONA_UPDATE)
    @PutMapping("/settings")
    public R<PersonaSettingsVO> saveSettings(
            @Valid @RequestBody(required = false) PersonaSettingsDTO body) {
        return R.ok(settingsService.saveSettings(SecurityUtils.currentUserId(), body));
    }

    /** 数字人总览：设置 + 问候 + 打卡统计 + 今日任务，一次返回 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/overview")
    public R<PersonaOverviewVO> overview() {
        return R.ok(overviewService.overview(SecurityUtils.currentUserId()));
    }

    /** 今日打卡，存在则更新 */
    @SaCheckPermission(PermissionConstants.PERSONA_UPDATE)
    @PutMapping("/checkins/today")
    public R<CheckinResultVO> checkinToday(
            @Valid @RequestBody(required = false) CheckinWriteRequest body) {
        return R.ok(checkinService.checkinToday(SecurityUtils.currentUserId(), body));
    }

    /** 打卡日历，缺省最近 30 天，最长 92 天 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/checkins")
    public R<List<CheckinVO>> calendar(
            @RequestParam(value = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(value = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return R.ok(checkinService.calendar(SecurityUtils.currentUserId(), from, to));
    }
}
