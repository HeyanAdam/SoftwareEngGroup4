// [精读] 所属任务：全文检索（管理端索引重建接口）。
// [精读] 文件定位：POST /api/v1/admin/search/reindex，只允许 SYSTEM_ADMIN 或 CONTENT_OPERATOR；body 可空（默认 ALL 全量），也可带 docId/questionId/kbId 做局部重建；通过 SearchReindexService @Async 异步执行，HTTP 线程不被 bulk 阻塞。
package com.group4.kaoyan.modules.search.controller;

import jakarta.validation.Valid;
import cn.dev33.satoken.annotation.SaCheckRole;
import cn.dev33.satoken.annotation.SaMode;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import com.group4.kaoyan.modules.search.service.SearchReindexService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;

/** 管理端索引重建（契约：POST /api/v1/admin/search/reindex）。 */
@RestController
@RequestMapping("/api/v1/admin/search")
@SaCheckRole(value = {"SYSTEM_ADMIN", "CONTENT_OPERATOR"}, mode = SaMode.OR)
@RequiredArgsConstructor
public class SearchAdminController {

    private final SearchReindexService reindexService;

    @AuditLog(module = "search", action = "REINDEX", resourceType = "SEARCH_INDEX")
    @PostMapping("/reindex")
    public CompletableFuture<R<ReindexResult>> reindex(
            @Valid @RequestBody(required = false) ReindexRequest request) {
        ReindexRequest effective = request == null
                ? new ReindexRequest("ALL", null, null, null) : request;
        return reindexService.reindexAsync(effective).thenApply(R::ok);
    }
}
