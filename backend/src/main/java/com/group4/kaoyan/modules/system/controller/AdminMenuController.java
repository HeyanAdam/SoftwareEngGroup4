package com.group4.kaoyan.modules.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.system.dto.MenuRequest;
import com.group4.kaoyan.modules.system.entity.SysMenu;
import com.group4.kaoyan.modules.system.service.MenuService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/menus")
@RequiredArgsConstructor
public class AdminMenuController {

    private final MenuService menuService;

    @SaCheckPermission("admin:role:list")
    @GetMapping
    public R<List<SysMenu>> list(@RequestParam(required = false) String scope) {
        return R.ok(menuService.listAll(scope));
    }

    @SaCheckPermission("admin:role:update")
    @PostMapping
    @AuditLog(module = "system", action = "CREATE_MENU", resourceType = "MENU")
    public R<SysMenu> create(@Valid @RequestBody MenuRequest request) {
        return R.ok(menuService.create(request));
    }

    @SaCheckPermission("admin:role:update")
    @PutMapping("/{id}")
    @AuditLog(module = "system", action = "UPDATE_MENU", resourceType = "MENU")
    public R<SysMenu> update(@PathVariable Long id, @Valid @RequestBody MenuRequest request) {
        return R.ok(menuService.update(id, request));
    }

    @SaCheckPermission("admin:role:update")
    @DeleteMapping("/{id}")
    @AuditLog(module = "system", action = "DELETE_MENU", resourceType = "MENU")
    public R<Void> delete(@PathVariable Long id) {
        menuService.delete(id);
        return R.ok();
    }
}
