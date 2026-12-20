// [精读] 所属任务：全文检索（搜索联想接口）。
// [精读] 文件定位：GET /api/v1/search/suggestions?q=&subjectCode=，返回知识点/资料/纠错联想（最多 8 条由配置决定）；需要 search:read 权限。
package com.group4.kaoyan.modules.search.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.service.SuggestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 搜索联想（契约：GET /api/v1/search/suggestions），默认最多 8 条。 */
@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SuggestionController {

    private final SuggestionService suggestionService;

    @SaCheckPermission("search:read")
    @GetMapping("/suggestions")
    public R<SuggestionResponse> suggestions(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "ALL") String subjectCode) {
        Long userId = StpUtil.getLoginIdAsLong();
        return R.ok(suggestionService.suggest(userId, q, subjectCode));
    }
}
