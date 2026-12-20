// [精读] 所属任务：全文检索（异步重建入口）。
// [精读] 作用：@Async("searchReindexExecutor") 提交 SearchIndexService.reindex，返回 CompletableFuture 给 SearchAdminController 转成异步 HTTP 响应；真正重建逻辑在 SearchIndexService。
package com.group4.kaoyan.modules.search.service;

import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

/** 管理端重建入口：@Async 让 HTTP 线程立即返回，Spring MVC 用异步响应接收结果。 */
@Service
@RequiredArgsConstructor
public class SearchReindexService {

    private final SearchIndexService indexService;

    @Async("searchReindexExecutor")
    public CompletableFuture<ReindexResult> reindexAsync(ReindexRequest request) {
        return CompletableFuture.completedFuture(indexService.reindex(request));
    }
}
