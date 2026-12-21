package com.group4.kaoyan.modules.auth.vo;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.Data;

import java.util.List;

/**
 * 当前用户响应（接口文档 3.4 / P1 任务 9）。邮箱只给脱敏值。
 */
@Data
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public class CurrentUserVO {

    private Long userId;
    private String username;
    private String nickname;
    private String emailMasked;
    private List<String> roles;
    private List<String> permissions;
    /**
     * 是否可进入后台控制台（/admin）。
     *
     * <p>后端统一口径：任意 {@code admin:*} 权限，或持有任一 ADMIN 范围菜单要求的权限码
     * （如 {@code kb:view}）。前端不再用「permissions 里有没有 admin: 前缀」自己猜。</p>
     */
    private boolean adminAccess;
    private boolean hasProfile;
}
