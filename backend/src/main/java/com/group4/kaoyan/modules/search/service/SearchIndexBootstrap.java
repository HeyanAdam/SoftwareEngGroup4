package com.group4.kaoyan.modules.search.service;

import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.Executor;

/**
 * 本地开发环境搜索索引自举。
 *
 * <p>Elasticsearch 镜像启动比 Spring Boot 慢，且新同学克隆仓库后没有任何索引/别名。
 * 后端就绪后在独立线程池里等待 ES，再只重建缺失的资料或题目索引，避免首屏搜索一直
 * 报“搜索索引尚未初始化”。索引已存在时不做任何事，也不会覆盖已导入的数据。</p>
 */
@Slf4j
@Component
public class SearchIndexBootstrap {

    private final SearchProperties properties;
    private final ElasticsearchSearchClient client;
    private final SearchIndexService indexService;
    private final Executor searchReindexExecutor;

    public SearchIndexBootstrap(SearchProperties properties,
                                ElasticsearchSearchClient client,
                                SearchIndexService indexService,
                                @Qualifier("searchReindexExecutor") Executor searchReindexExecutor) {
        this.properties = properties;
        this.client = client;
        this.indexService = indexService;
        this.searchReindexExecutor = searchReindexExecutor;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (!properties.isEnabled() || !properties.isAutoInit()) {
            return;
        }
        searchReindexExecutor.execute(this::initializeSafely);
    }

    /**
     * 同步执行初始化逻辑，供后台线程和单元测试直接调用。
     * 所有异常都在这里消化：搜索索引初始化失败不能影响主应用启动。
     */
    void initializeSafely() {
        int attempts = Math.max(1, properties.getAutoInitRetryAttempts());
        long delayMs = Math.max(0, properties.getAutoInitRetryDelayMs());
        for (int attempt = 1; attempt <= attempts; attempt++) {
            try {
                if (client.ping()) {
                    initializeMissingIndices();
                    return;
                }
                if (attempt < attempts) {
                    log.info("等待 Elasticsearch 就绪（{}/{}），{} ms 后重试...",
                            attempt, attempts, delayMs);
                    sleep(delayMs);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("搜索索引自动初始化被中断");
                return;
            } catch (Exception e) {
                log.warn("搜索索引自动初始化失败（第 {}/{} 次）：{}",
                        attempt, attempts, e.getMessage());
                if (attempt < attempts) {
                    try {
                        sleep(delayMs);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        log.warn("搜索索引自动初始化被中断");
                        return;
                    }
                }
            }
        }
        log.warn("Elasticsearch 暂不可用，跳过搜索索引自动初始化；"
                + "后端启动后可由管理员调用 /api/v1/admin/search/reindex 重试");
    }

    private void initializeMissingIndices() {
        boolean materialReady = !client.aliasIndices(properties.getMaterialAlias()).isEmpty();
        boolean questionReady = !client.aliasIndices(properties.getQuestionAlias()).isEmpty();
        if (materialReady && questionReady) {
            log.debug("搜索索引已就绪，跳过自动重建");
            return;
        }

        String target;
        if (!materialReady && !questionReady) {
            target = SearchConstants.REINDEX_ALL;
        } else if (!materialReady) {
            target = SearchConstants.REINDEX_MATERIAL;
        } else {
            target = SearchConstants.REINDEX_QUESTION;
        }

        log.info("检测到搜索索引尚未初始化，开始自动重建 target={}", target);
        ReindexResult result = indexService.reindex(new ReindexRequest(target, null, null, null));
        log.info("搜索索引自动初始化完成 target={} indexed={} duration={}ms",
                result.target(), result.indexedCount(), result.durationMs());
        if (result.indexedCount() == 0) {
            log.info("搜索索引已就绪，但当前数据库还没有已发布的可检索内容；"
                    + "导入并发布资料或题目后即可搜索");
        }
    }

    private static void sleep(long delayMs) throws InterruptedException {
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
    }
}
