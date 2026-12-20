package com.group4.kaoyan.modules.system.controller;

import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.system.entity.SysDictItem;
import com.group4.kaoyan.modules.system.service.DictionaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/dictionaries")
@RequiredArgsConstructor
public class DictionaryController {

    private final DictionaryService dictionaryService;

    @GetMapping("/{dictType}")
    public R<List<SysDictItem>> items(@PathVariable String dictType) {
        return R.ok(dictionaryService.enabledItems(dictType));
    }
}
