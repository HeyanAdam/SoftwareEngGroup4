package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Executor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("搜索索引启动自动初始化")
class SearchIndexBootstrapTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> MATERIAL_FIELDS = fieldsOf("elasticsearch/kaoyan_material_v1.json");
    private static final Set<String> QUESTION_FIELDS = fieldsOf("elasticsearch/kaoyan_question_v1.json");

    private SearchProperties properties;
    private ElasticsearchSearchClient client;
    private SearchIndexService indexService;
    private SearchIndexBootstrap bootstrap;

    @BeforeEach
    void setUp() {
        properties = new SearchProperties();
        properties.setAutoInit(true);
        properties.setAutoInitRetryAttempts(1);
        properties.setAutoInitRetryDelayMs(0);
        client = mock(ElasticsearchSearchClient.class);
        indexService = mock(SearchIndexService.class);
        Executor directExecutor = Runnable::run;
        bootstrap = new SearchIndexBootstrap(properties, client, indexService, directExecutor, MAPPER);
        when(client.aliasMappingFields(properties.getMaterialAlias())).thenReturn(MATERIAL_FIELDS);
        when(client.aliasMappingFields(properties.getQuestionAlias())).thenReturn(QUESTION_FIELDS);
    }

    @Test
    @DisplayName("关闭搜索或自动初始化时不触发任何 ES 请求")
    void skipsWhenDisabled() {
        properties.setEnabled(false);
        bootstrap.onApplicationReady();
        verifyNoInteractions(client, indexService);

        properties.setEnabled(true);
        properties.setAutoInit(false);
        bootstrap.onApplicationReady();
        verifyNoInteractions(client, indexService);
    }

    @Test
    @DisplayName("资料与题目别名都缺失时执行 ALL 重建")
    void createsAllIndicesWhenBothMissing() {
        stubAliases(Set.of(), Set.of());
        when(client.ping()).thenReturn(true);
        when(indexService.reindex(any())).thenReturn(result("ALL"));

        bootstrap.onApplicationReady();

        assertEquals("ALL", capturedTarget());
    }

    @Test
    @DisplayName("只缺资料索引时只重建 MATERIAL，不覆盖已有题目索引")
    void createsOnlyMissingMaterialIndex() {
        stubAliases(Set.of(), Set.of("kaoyan_question_v1"));
        when(client.ping()).thenReturn(true);
        when(indexService.reindex(any())).thenReturn(result("MATERIAL"));

        bootstrap.initializeSafely();

        assertEquals("MATERIAL", capturedTarget());
    }

    @Test
    @DisplayName("只缺题目索引时只重建 QUESTION，不覆盖已有资料索引")
    void createsOnlyMissingQuestionIndex() {
        stubAliases(Set.of("kaoyan_material_v1"), Set.of());
        when(client.ping()).thenReturn(true);
        when(indexService.reindex(any())).thenReturn(result("QUESTION"));

        bootstrap.initializeSafely();

        assertEquals("QUESTION", capturedTarget());
    }

    @Test
    @DisplayName("两个读别名都已存在且 mapping 字段完整时不重建，保留现有索引数据")
    void keepsExistingIndices() {
        stubAliases(Set.of("kaoyan_material_v1"), Set.of("kaoyan_question_v1"));
        when(client.ping()).thenReturn(true);

        bootstrap.initializeSafely();

        verify(indexService, never()).reindex(any());
    }

    @Test
    @DisplayName("别名存在但题目索引 mapping 缺少 suggest 字段时只重建 QUESTION")
    void rebuildsQuestionIndexWhenMappingIsOutdated() {
        stubAliases(Set.of("kaoyan_material_v1"), Set.of("kaoyan_question_v1"));
        when(client.aliasMappingFields(properties.getQuestionAlias()))
                .thenReturn(Set.of("id", "questionId", "stem"));
        when(client.ping()).thenReturn(true);
        when(indexService.reindex(any())).thenReturn(result("QUESTION"));

        bootstrap.initializeSafely();

        assertEquals("QUESTION", capturedTarget());
    }

    @Test
    @DisplayName("别名存在但资料索引 mapping 缺少 suggest 字段时只重建 MATERIAL")
    void rebuildsMaterialIndexWhenMappingIsOutdated() {
        stubAliases(Set.of("kaoyan_material_v1"), Set.of("kaoyan_question_v1"));
        when(client.aliasMappingFields(properties.getMaterialAlias())).thenReturn(Set.of("id", "docId"));
        when(client.ping()).thenReturn(true);
        when(indexService.reindex(any())).thenReturn(result("MATERIAL"));

        bootstrap.initializeSafely();

        assertEquals("MATERIAL", capturedTarget());
    }

    private static Set<String> fieldsOf(String resource) {
        try (InputStream in = new ClassPathResource(resource).getInputStream()) {
            JsonNode properties = MAPPER.readTree(in).path("mappings").path("properties");
            Set<String> fields = new LinkedHashSet<>();
            properties.fieldNames().forEachRemaining(fields::add);
            return fields;
        } catch (Exception e) {
            throw new IllegalStateException("读取 mapping 模板失败：" + resource, e);
        }
    }

    @Test
    @DisplayName("ES 启动较慢时会在后台等待并重试成功后初始化")
    void retriesUntilElasticsearchIsReady() {
        properties.setAutoInitRetryAttempts(2);
        stubAliases(Set.of(), Set.of());
        when(client.ping()).thenReturn(false, true);
        when(indexService.reindex(any())).thenReturn(result("ALL"));

        bootstrap.initializeSafely();

        verify(client, times(2)).ping();
        assertEquals("ALL", capturedTarget());
    }

    @Test
    @DisplayName("ES 始终不可用时静默跳过，不阻断应用启动")
    void skipsWhenElasticsearchUnavailable() {
        properties.setAutoInitRetryAttempts(2);
        when(client.ping()).thenReturn(false);

        bootstrap.initializeSafely();

        verify(client, times(2)).ping();
        verify(client, never()).aliasIndices(anyString());
        verify(indexService, never()).reindex(any());
    }

    private void stubAliases(Set<String> materialIndices, Set<String> questionIndices) {
        when(client.aliasIndices(properties.getMaterialAlias())).thenReturn(materialIndices);
        when(client.aliasIndices(properties.getQuestionAlias())).thenReturn(questionIndices);
    }

    private String capturedTarget() {
        ArgumentCaptor<ReindexRequest> captor = ArgumentCaptor.forClass(ReindexRequest.class);
        verify(indexService).reindex(captor.capture());
        return captor.getValue().target();
    }

    private static ReindexResult result(String target) {
        return new ReindexResult(target, "kaoyan_v1", 1, 10, "kaoyan_read");
    }
}
