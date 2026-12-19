package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executor;

// [精读] 所属任务：全文检索（启动自动初始化索引）。
// [精读] 文件定位：监听 ApplicationReadyEvent，在 searchReindexExecutor 线程里等待 ES ping 成功（最多 autoInitRetryAttempts 次、每次间隔 autoInitRetryDelayMs）→ 只对缺失别名或 mapping 缺少当前模板字段的索引（资料/题目）做一次全量重建；ES 一直不可用只 warn 不影响主应用启动。
// [精读] 答辩要点：新环境/清库后搜索不会一直“索引未初始化”；只有 mapping 与当前模板一致且别名存在时才跳过；mapping 旧版本（例如缺 suggest 字段）会被识别为未就绪并重建，避免升级后 bulk 写入全部失败；初始化失败可由管理员调 POST /api/v1/admin/search/reindex 重试。
/**
 * 本地开发环境搜索索引自举。
 *
 * <p>Elasticsearch 镜像启动比 Spring Boot 慢，且新同学克隆仓库后没有任何索引/别名。
 * 后端就绪后在独立线程池里等待 ES，再只重建缺失或 mapping 已落后的资料/题目索引，避免首屏搜索一直
 * 报“搜索索引尚未初始化”。索引存在且字段与当前 mapping 模板一致时不做任何事，也不会覆盖已导入的数据。</p>
 */
@Slf4j
@Component
public class SearchIndexBootstrap {

    private static final String MATERIAL_MAPPING = "elasticsearch/kaoyan_material_v1.json";
    private static final String QUESTION_MAPPING = "elasticsearch/kaoyan_question_v1.json";

    private final SearchProperties properties;
    private final ElasticsearchSearchClient client;
    private final SearchIndexService indexService;
    private final Executor searchReindexExecutor;
    private final ObjectMapper objectMapper;

    public SearchIndexBootstrap(SearchProperties properties,
                                ElasticsearchSearchClient client,
                                SearchIndexService indexService,
                                @Qualifier("searchReindexExecutor") Executor searchReindexExecutor,
                                ObjectMapper objectMapper) {
        this.properties = properties;
        this.client = client;
        this.indexService = indexService;
        this.searchReindexExecutor = searchReindexExecutor;
        this.objectMapper = objectMapper;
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

    // [精读] 自举入口：逐个检查别名是否存在、索引 mapping 是否包含当前模板的全部字段（如 suggest）。
    // [精读] 旧索引（字段落后）视同“未就绪”，按侧重建（ALL / MATERIAL / QUESTION），已就绪的一侧不动。
    private void initializeMissingIndices() {
        IndexState material = inspect(properties.getMaterialAlias(), MATERIAL_MAPPING);
        IndexState question = inspect(properties.getQuestionAlias(), QUESTION_MAPPING);
        if (material.ready() && question.ready()) {
            log.debug("搜索索引已就绪，跳过自动重建");
            return;
        }

        String target;
        if (!material.ready() && !question.ready()) {
            target = SearchConstants.REINDEX_ALL;
        } else if (!material.ready()) {
            target = SearchConstants.REINDEX_MATERIAL;
        } else {
            target = SearchConstants.REINDEX_QUESTION;
        }

        log.info("检测到搜索索引尚未初始化或 mapping 已过期，开始自动重建 target={}", target);
        ReindexResult result = indexService.reindex(new ReindexRequest(target, null, null, null));
        log.info("搜索索引自动初始化完成 target={} indexed={} duration={}ms",
                result.target(), result.indexedCount(), result.durationMs());
        if (result.indexedCount() == 0) {
            log.info("搜索索引已就绪，但当前数据库还没有已发布的可检索内容；"
                    + "导入并发布资料或题目后即可搜索");
        }
    }

    /**
     * 检查一侧索引状态：别名不存在 → 未就绪；别名存在但 mapping 缺少当前模板字段 → 未就绪（需要重建）。
     * 模板读取失败时不误判为过期，避免因为读不到资源而在每次启动时重建索引。
     */
    private IndexState inspect(String alias, String mappingResource) {
        if (client.aliasIndices(alias).isEmpty()) {
            return new IndexState(false, Set.of());
        }
        Set<String> required = templateFields(mappingResource);
        if (required.isEmpty()) {
            return new IndexState(true, Set.of());
        }
        Set<String> missing = new LinkedHashSet<>(required);
        missing.removeAll(client.aliasMappingFields(alias));
        if (!missing.isEmpty()) {
            log.warn("索引 {} 的 mapping 缺少当前模板字段 {}，将自动重建（旧索引切别名后保留）",
                    alias, missing);
            return new IndexState(false, missing);
        }
        return new IndexState(true, Set.of());
    }

    /** 从 classpath 的 mapping 模板读取第一层 properties 字段名。 */
    private Set<String> templateFields(String mappingResource) {
        try (InputStream in = new ClassPathResource(mappingResource).getInputStream()) {
            JsonNode properties = objectMapper.readTree(in).path("mappings").path("properties");
            Set<String> fields = new LinkedHashSet<>();
            if (properties.isObject()) {
                properties.fieldNames().forEachRemaining(fields::add);
            }
            return fields;
        } catch (Exception e) {
            log.warn("读取 ES mapping 模板失败 {}：{}", mappingResource, e.getMessage());
            return Set.of();
        }
    }

    private record IndexState(boolean ready, Set<String> missingFields) {
    }

    private static void sleep(long delayMs) throws InterruptedException {
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }
    }
}
