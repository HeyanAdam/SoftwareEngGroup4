package com.group4.kaoyan.modules.persona.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.SecurityUtils;
import com.group4.kaoyan.modules.persona.dto.PersonaCheckinRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaCheckinResultVO;
import com.group4.kaoyan.modules.persona.dto.PersonaGreetingVO;
import com.group4.kaoyan.modules.persona.dto.PersonaOverviewVO;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsUpdateRequest;
import com.group4.kaoyan.modules.persona.dto.PersonaSettingsVO;
import com.group4.kaoyan.modules.persona.service.PersonaService;
import com.group4.kaoyan.platform.idempotency.Idempotent;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数字人 Controller。
 *
 * <p>路径挂在 /api/v1/persona 下：数字人是本人单例资源，与 /api/v1/user 下
 * profile、study-goals 的归属型子资源写法一致，不放进独立集合。</p>
 *
 * <p>权限分两档：读接口 persona:view，写接口 persona:update。学生角色默认拿到这两条，
 * 见 V28 迁移脚本。</p>
 */
@RestController
@RequestMapping("/api/v1/persona")
@RequiredArgsConstructor
public class PersonaController {

    private final PersonaService personaService;

    /** 读取数字人配置，未配置过返回默认值 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/settings")
    public R<PersonaSettingsVO> getSettings() {
        return R.ok(personaService.getSettings(SecurityUtils.currentUserId()));
    }

    /** 修改配置，未传的字段保持原值 */
    @SaCheckPermission(PermissionConstants.PERSONA_UPDATE)
    @PutMapping("/settings")
    public R<PersonaSettingsVO> updateSettings(@RequestBody PersonaSettingsUpdateRequest req) {
        return R.ok(personaService.updateSettings(SecurityUtils.currentUserId(), req));
    }

    /** 伴学概览：配置 + 连续天数 + 打卡统计一次返回 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/overview")
    public R<PersonaOverviewVO> overview() {
        return R.ok(personaService.overview(SecurityUtils.currentUserId()));
    }

    /** 数字人问候语，按当前时段与人设生成 */
    @SaCheckPermission(PermissionConstants.PERSONA_VIEW)
    @GetMapping("/greeting")
    public R<PersonaGreetingVO> greeting() {
        return R.ok(personaService.greeting(SecurityUtils.currentUserId()));
    }

    /**
     * 每日打卡。要求请求头 Idempotency-Key：网络重试或双击按钮时回放上次结果，
     * 不会产生第二条记录。
     */
    @SaCheckPermission(PermissionConstants.PERSONA_UPDATE)
    @Idempotent
    @PostMapping("/checkins")
    public R<PersonaCheckinResultVO> checkin(
            @RequestBody(required = false) PersonaCheckinRequest req) {
        return R.ok(personaService.checkin(SecurityUtils.currentUserId(), req));
    }
}