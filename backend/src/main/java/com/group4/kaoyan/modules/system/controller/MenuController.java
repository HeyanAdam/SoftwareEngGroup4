package com.group4.kaoyan.modules.system.controller;

import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.system.dto.MenuVO;
import com.group4.kaoyan.modules.system.service.MenuService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/menus")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    /** 登录后按当前用户权限返回菜单树；不得把全部菜单直接暴露给学生端。 */
    @GetMapping("/my")
    public R<List<MenuVO>> my(@RequestParam(defaultValue = "USER") String scope) {
        return R.ok(menuService.myMenus(scope));
    }
}
