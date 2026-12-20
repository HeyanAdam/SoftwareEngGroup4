package com.group4.kaoyan.modules.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MenuRequest(
        Long parentId,
        @NotBlank(message = "菜单标识不能为空")
        @Size(max = 64, message = "菜单标识不能超过 64 位")
        String menuKey,
        @NotBlank(message = "菜单标题不能为空")
        @Size(max = 64, message = "菜单标题不能超过 64 位")
        String title,
        @Size(max = 255, message = "路由路径不能超过 255 位")
        String path,
        @Size(max = 128, message = "组件标识不能超过 128 位")
        String component,
        @Size(max = 64, message = "图标不能超过 64 位")
        String icon,
        @NotBlank(message = "菜单类型不能为空")
        String menuType,
        @Size(max = 512, message = "权限码列表不能超过 512 位")
        String permissionCodes,
        @NotBlank(message = "菜单范围不能为空")
        String scope,
        Integer sortNo,
        Integer visible,
        Integer status) {
}
