package com.group4.kaoyan.modules.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.system.dto.DictItemRequest;
import com.group4.kaoyan.modules.system.dto.DictTypeRequest;
import com.group4.kaoyan.modules.system.entity.SysDictItem;
import com.group4.kaoyan.modules.system.entity.SysDictType;
import com.group4.kaoyan.modules.system.service.DictionaryService;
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
@RequestMapping("/api/v1/admin/dictionaries")
@RequiredArgsConstructor
public class AdminDictionaryController {

    private final DictionaryService dictionaryService;

    @SaCheckPermission("admin:role:list")
    @GetMapping("/types")
    public R<List<SysDictType>> types() {
        return R.ok(dictionaryService.listTypes());
    }

    @SaCheckPermission("admin:role:update")
    @PostMapping("/types")
    @AuditLog(module = "system", action = "CREATE_DICT_TYPE", resourceType = "DICT_TYPE")
    public R<SysDictType> createType(@Valid @RequestBody DictTypeRequest request) {
        return R.ok(dictionaryService.createType(request));
    }

    @SaCheckPermission("admin:role:update")
    @PutMapping("/types/{id}")
    @AuditLog(module = "system", action = "UPDATE_DICT_TYPE", resourceType = "DICT_TYPE")
    public R<SysDictType> updateType(@PathVariable Long id,
                                     @Valid @RequestBody DictTypeRequest request) {
        return R.ok(dictionaryService.updateType(id, request));
    }

    @SaCheckPermission("admin:role:update")
    @DeleteMapping("/types/{id}")
    @AuditLog(module = "system", action = "DELETE_DICT_TYPE", resourceType = "DICT_TYPE")
    public R<Void> deleteType(@PathVariable Long id) {
        dictionaryService.deleteType(id);
        return R.ok();
    }

    @SaCheckPermission("admin:role:list")
    @GetMapping("/items")
    public R<List<SysDictItem>> items(@RequestParam String dictType) {
        return R.ok(dictionaryService.listItems(dictType));
    }

    @SaCheckPermission("admin:role:update")
    @PostMapping("/items")
    @AuditLog(module = "system", action = "CREATE_DICT_ITEM", resourceType = "DICT_ITEM")
    public R<SysDictItem> createItem(@Valid @RequestBody DictItemRequest request) {
        return R.ok(dictionaryService.createItem(request));
    }

    @SaCheckPermission("admin:role:update")
    @PutMapping("/items/{id}")
    @AuditLog(module = "system", action = "UPDATE_DICT_ITEM", resourceType = "DICT_ITEM")
    public R<SysDictItem> updateItem(@PathVariable Long id,
                                     @Valid @RequestBody DictItemRequest request) {
        return R.ok(dictionaryService.updateItem(id, request));
    }

    @SaCheckPermission("admin:role:update")
    @DeleteMapping("/items/{id}")
    @AuditLog(module = "system", action = "DELETE_DICT_ITEM", resourceType = "DICT_ITEM")
    public R<Void> deleteItem(@PathVariable Long id) {
        dictionaryService.deleteItem(id);
        return R.ok();
    }
}
