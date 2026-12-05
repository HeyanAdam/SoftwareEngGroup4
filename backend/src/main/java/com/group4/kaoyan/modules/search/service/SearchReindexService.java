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
