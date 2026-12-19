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
