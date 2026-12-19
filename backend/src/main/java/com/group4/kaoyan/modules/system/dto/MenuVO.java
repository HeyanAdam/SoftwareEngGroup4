package com.group4.kaoyan.modules.system.dto;

import java.util.ArrayList;
import java.util.List;

public record MenuVO(
        Long id,
        Long parentId,
        String menuKey,
        String title,
        String path,
        String component,
        String icon,
        String menuType,
        String permissionCodes,
        String scope,
        Integer sortNo,
        List<MenuVO> children) {

    public MenuVO withChildren(List<MenuVO> value) {
        return new MenuVO(id, parentId, menuKey, title, path, component, icon,
                menuType, permissionCodes, scope, sortNo, List.copyOf(value));
    }

    public static MenuVO from(com.group4.kaoyan.modules.system.entity.SysMenu menu) {
        return new MenuVO(
                menu.getId(), menu.getParentId(), menu.getMenuKey(), menu.getTitle(),
                menu.getPath(), menu.getComponent(), menu.getIcon(), menu.getMenuType(),
                menu.getPermissionCodes(), menu.getScope(), menu.getSortNo(), new ArrayList<>());
    }
}
