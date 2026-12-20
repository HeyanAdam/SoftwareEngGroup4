// [精读] 所属任务：全文检索（学生搜索接口）。
// [精读] 文件定位：GET /api/v1/search（关键词/类型/科目/知识点/排序/游标/size/autoCorrect）与 GET /api/v1/search/subjects；都要求 search:read 权限，用户 id 取登录态用于记录搜索历史。
// [精读] 易混：q 为必填参数但允许空串（按科目浏览模式由 Service 判定）；autoCorrect 默认 true，传 false 时不做纠错。
package com.group4.kaoyan.modules.search.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.search.dto.SearchResponse;
import com.group4.kaoyan.modules.search.dto.SearchSubjectsResponse;
import com.group4.kaoyan.modules.search.service.SearchService;
import com.group4.kaoyan.modules.search.service.SearchSubjectService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 学生全文搜索（契约：GET /api/v1/search）。 */
@RestController
@RequestMapping("/api/v1/search")
@RequiredArgsConstructor
public class SearchController {

    private final SearchService searchService;
    private final SearchSubjectService subjectService;

    /** 已收录科目：搜索首页“按科目浏览”据此决定入口是否可用。 */
    @SaCheckPermission("search:read")
    @GetMapping("/subjects")
    public R<SearchSubjectsResponse> subjects() {
        return R.ok(subjectService.subjects());
    }

    @SaCheckPermission("search:read")
    @GetMapping
    public R<SearchResponse> search(
            @RequestParam String q,
            @RequestParam(defaultValue = "ALL") String type,
            @RequestParam(defaultValue = "ALL") String subjectCode,
            @RequestParam(required = false) Long knowledgePointId,
            @RequestParam(defaultValue = "relevance") String sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer size,
            @RequestParam(defaultValue = "true") boolean autoCorrect) {
        Long userId = StpUtil.getLoginIdAsLong();
        return R.ok(searchService.search(userId, q, type, subjectCode, knowledgePointId,
                sort, cursor, size, autoCorrect));
    }
}
