package com.group4.kaoyan.modules.search;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.client.SearchUnavailableException;
import com.group4.kaoyan.modules.search.dto.SearchResponse;
import com.group4.kaoyan.modules.search.service.SearchHistoryService;
import com.group4.kaoyan.modules.search.service.SearchCorrectionService;
import com.group4.kaoyan.modules.search.service.SearchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("全文搜索服务")
class SearchServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ElasticsearchSearchClient client;
    private SearchHistoryService historyService;
    private SearchProperties properties;
    private SearchService service;
    private SearchCorrectionService correctionService;

    @BeforeEach
    void setUp() {
        client = mock(ElasticsearchSearchClient.class);
        historyService = mock(SearchHistoryService.class);
        properties = new SearchProperties();
        correctionService = mock(SearchCorrectionService.class);
        service = new SearchService(client, properties, objectMapper, historyService,
                correctionService);
    }

    @Test
    @DisplayName("ALL 搜索一次打两个读别名，资料与题目 should 分支、高亮与过滤都正确")
    void allSearchBuildsMultiIndexQuery() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());

        SearchResponse response = service.search(1L, " 极限 ", null, null, null, null, null, 20);

        assertTrue(response.items().isEmpty());
        ArgumentCaptor<String> indices = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(indices.capture(), body.capture());
        assertEquals("kaoyan_material_read,kaoyan_question_read", indices.getAllValues().get(0));

        JsonNode query = objectMapper.valueToTree(body.getAllValues().get(0));
        assertEquals(2, query.path("query").path("bool").path("should").size());
        assertEquals("PUBLISHED", query.path("query").path("bool").path("filter").get(0)
                .path("term").path("publishStatus").asText());
        assertEquals(21, query.path("size").asInt());
        assertEquals("<em>", query.path("highlight").path("pre_tags").get(0).asText());
        assertEquals("_score", query.path("sort").get(0).fieldNames().next());
        assertEquals("极限", query.path("query").path("bool").path("should").get(0)
                .path("bool").path("must").get(0).path("multi_match").path("query").asText());
        verify(historyService).recordSafely(1L, "极限", "ALL", 0);
    }

    @Test
    @DisplayName("LECTURE 只查资料索引，并加 resultType 过滤")
    void lectureSearchFiltersResultType() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());

        service.search(1L, "极限", "lecture", "math1", 9L, "difficulty", null, 10);

        ArgumentCaptor<String> indices = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(indices.capture(), body.capture());
        assertEquals("kaoyan_material_read", indices.getAllValues().get(0));
        JsonNode query = objectMapper.valueToTree(body.getAllValues().get(0));
        assertEquals(1, query.path("query").path("bool").path("should").size());
        assertEquals("MATH1", query.path("query").path("bool").path("filter").get(1)
                .path("term").path("subjectCode").asText());
        assertEquals(9L, query.path("query").path("bool").path("filter").get(2)
                .path("term").path("knowledgePointIds").asLong());
        assertEquals("difficultyRank", query.path("sort").get(0).fieldNames().next());
        assertFalse(query.path("query").path("bool").path("should").get(0)
                .path("bool").path("filter").toString().contains("questionId"));
    }

    @Test
    @DisplayName("超过一页时生成 base64 游标，第二页用原 sort 值做 search_after")
    void cursorRoundTripUsesSearchAfter() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(twoHitResponse());

        SearchResponse first = service.search(1L, "极限", "ALL", "ALL", null, "relevance", null, 1);
        assertTrue(first.hasMore());
        assertEquals(1, first.items().size());
        assertNotNull(first.nextCursor());
        assertEquals("<em>极限</em>", first.items().get(0).titleHighlight());

        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());
        service.search(1L, "极限", "ALL", "ALL", null, "relevance", first.nextCursor(), 1);

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(anyString(), body.capture());
        JsonNode second = objectMapper.valueToTree(body.getAllValues().get(1));
        assertEquals(1.2, second.path("search_after").get(0).asDouble());
        assertEquals(1700000000000L, second.path("search_after").get(1).asLong());
        assertEquals("material-1-1", second.path("search_after").get(2).asText());
    }

    @Test
    @DisplayName("非法 cursor 直接 400，不访问 ES")
    void invalidCursorRejected() {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));

        assertThrows(BizException.class, () ->
                service.search(1L, "极限", "ALL", null, null, null, "e30", 20));
        verify(client, never()).search(anyString(), anyMap());
    }

    @Test
    @DisplayName("空结果触发 term suggester，返回纠错词")
    void emptyResultReturnsSpellSuggestion() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenAnswer(invocation -> {
            Map<String, Object> body = invocation.getArgument(1);
            if (body.containsKey("suggest")) {
                return objectMapper.readTree("""
                        {"suggest":{"spell":[{"options":[{"text":"极限"}]}]}}
                        """);
            }
            return emptyResponse();
        });

        SearchResponse response = service.search(1L, "极线", "ALL", null, null, null, null, 20);

        assertEquals("极限", response.suggestion());
    }

    @Test
    @DisplayName("高亮只保留 <em>，脚本标签被剥离")
    void highlightSanitized() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"hits":{"hits":[{
                  "_score":1.0,
                  "_source":{"id":"material-1-1","resultType":"LECTURE","title":"极限",
                             "content":"内容","subjectCode":"MATH1","updatedAt":"1700000000000"},
                  "highlight":{"title":["<script>alert(1)</script><em>极限</em>"]},
                  "sort":[1.0,1700000000000,"material-1-1"]
                }]}}
                """));

        SearchResponse response = service.search(1L, "极限", "LECTURE", null, null, null, null, 20);

        assertEquals("<em>极限</em>", response.items().get(0).titleHighlight());
        assertFalse(response.items().get(0).titleHighlight().contains("script"));
    }

    @Test
    @DisplayName("纠正短语被分词拆成多个高亮时合并成一个连续 <em>")
    void adjacentHighlightTokensAreMergedIntoPhrase() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"hits":{"hits":[{
                  "_score":1.0,
                  "_source":{"id":"material-1-1","resultType":"LECTURE","title":"拉格朗日中值定理",
                             "content":"内容","subjectCode":"MATH1","updatedAt":"1700000000000"},
                  "highlight":{"title":["拉格朗日<em>中值</em><em>定理</em>"]},
                  "sort":[1.0,1700000000000,"material-1-1"]
                }]}}
                """));

        SearchResponse response = service.search(1L, "中值定理", "LECTURE", null, null,
                null, null, 20);

        assertEquals("拉格朗日<em>中值定理</em>", response.items().get(0).titleHighlight());
    }

    @Test
    @DisplayName("ES 关闭时抛 SearchUnavailableException，由全局异常映射 503")
    void disabledSearchFailsFast() {
        doThrow(new SearchUnavailableException("搜索未启用"))
                .when(client).requireEnabled();

        assertThrows(SearchUnavailableException.class, () ->
                service.search(1L, "极限", "ALL", null, null, null, null, 20));
        verify(client, never()).search(anyString(), anyMap());
    }

    @Test
    @DisplayName("别名未初始化时提示执行全量重建")
    void missingAliasExplainsReindex() {
        when(client.aliasIndices(anyString())).thenReturn(Set.of());

        SearchUnavailableException error = assertThrows(SearchUnavailableException.class, () ->
                service.search(1L, "极限", "ALL", null, null, null, null, 20));
        assertTrue(error.getMessage().contains("全量重建"));
    }

    @Test
    @DisplayName("page 大小与关键词边界")
    void parameterValidation() {
        assertThrows(BizException.class, () -> service.search(1L, " ", "ALL", null, null, null, null, 20));
        assertThrows(BizException.class, () -> service.search(1L, "a".repeat(101), "ALL", null, null, null, null, 20));
        assertThrows(BizException.class, () -> service.search(1L, "极限", "BAD", null, null, null, null, 20));
        assertThrows(BizException.class, () -> service.search(1L, "极限", "ALL", null, null, null, null, 51));
        verify(client, never()).search(anyString(), anyMap());
    }

    @Test
    @DisplayName("按科目浏览：无关键词时用 filter 直接列科目资料，不拼 multi_match")
    void subjectBrowseWithoutKeyword() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());

        service.search(1L, "", "LECTURE", "MATH1", null, "updatedAt", null, 20);

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(anyString(), body.capture());
        JsonNode query = objectMapper.valueToTree(body.getAllValues().get(0));
        JsonNode bool = query.path("query").path("bool");
        assertFalse(bool.toString().contains("multi_match"));
        assertTrue(bool.path("should").toString().contains("exists"));
        assertEquals("MATH1", bool.path("filter").get(1).path("term").path("subjectCode").asText());
        verify(historyService, never()).recordSafely(anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("知识点字段参与高亮，并同时返回知识点 id 供前端点击筛选")
    void knowledgePointHighlightAndIds() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"hits":{"hits":[{
                  "_score":1.0,
                  "_source":{"id":"material-1-1","resultType":"LECTURE","title":"讲义",
                             "content":"正文","subjectCode":"MATH1","updatedAt":"1700000000000",
                             "knowledgePointIds":[7,8],"knowledgePointNames":["二重积分","极坐标"]},
                  "highlight":{"knowledgePointNames":["<em>二重</em>积分"]},
                  "sort":[1.0,1700000000000,"material-1-1"]
                }]}}
                """));

        SearchResponse response = service.search(1L, "二重", "LECTURE", null, null, null, null, 20);
        SearchResponse.SearchItem item = response.items().get(0);

        assertEquals(List.of(7L, 8L), item.knowledgePointIds());
        assertEquals("<em>二重</em>积分", item.knowledgePointHighlights().get(0));
        assertEquals("极坐标", item.knowledgePointHighlights().get(1));
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(anyString(), body.capture());
        JsonNode query = objectMapper.valueToTree(body.getAllValues().get(0));
        assertTrue(query.path("highlight").path("fields").has("knowledgePointNames"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"拉格朗日中值定理", "二重积分", "全概率公式", "二次型", "极限"})
    @DisplayName("每个验收关键词都至少有一处 <em>：ES 没给高亮时用原词兜底")
    void everyAcceptanceKeywordHasEm(String keyword) throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        String response = """
                {"hits":{"hits":[{
                  "_score":1.0,
                  "_source":{"id":"material-1-1","resultType":"LECTURE","title":"%s的定义",
                             "content":"与关键词无关的正文","subjectCode":"MATH1",
                             "updatedAt":"1700000000000"},
                  "sort":[1.0,1700000000000,"material-1-1"]
                }]}}
                """.formatted(keyword);
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree(response));

        SearchResponse result = service.search(1L, keyword, "LECTURE", null, null, null, null, 20);
        SearchResponse.SearchItem item = result.items().get(0);

        assertTrue(item.titleHighlight().contains("<em>" + keyword + "</em>"),
                () -> "标题高亮缺少关键词：" + item.titleHighlight());
    }

    @Test
    @DisplayName("补 <em> 只标关键词，脚本标签仍被剥离")
    void fallbackHighlightEscapesHtml() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"hits":{"hits":[{
                  "_score":1.0,
                  "_source":{"id":"material-1-1","resultType":"LECTURE",
                             "title":"<script>alert(1)</script>极限",
                             "content":"正文","subjectCode":"MATH1","updatedAt":"1700000000000"},
                  "sort":[1.0,1700000000000,"material-1-1"]
                }]}}
                """));

        SearchResponse response = service.search(1L, "极限", "LECTURE", null, null, null, null, 20);

        assertTrue(response.items().get(0).titleHighlight().endsWith("<em>极限</em>"));
        assertFalse(response.items().get(0).titleHighlight().contains("<script"));
    }

    @Test
    @DisplayName("高置信度纠错直接成为有效查询，不再用原错字作为必须条件")
    void correctionBecomesEffectiveQuery() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(twoHitResponse());
        when(correctionService.correct("中直定理", "ALL")).thenReturn("中值定理");

        SearchResponse response = service.search(1L, "中直定理", "ALL", "ALL",
                null, "relevance", null, 20);

        assertFalse(response.items().isEmpty());
        assertEquals("中值定理", response.suggestion());
        assertEquals("中值定理", response.effectiveQuery());
        assertTrue(response.autoCorrected());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(anyString(), body.capture());
        String materialBranch = objectMapper.valueToTree(body.getAllValues())
                .path(0).path("query").path("bool").path("should").get(0).toString();
        assertTrue(materialBranch.contains("\"query\":\"中值定理\""), materialBranch);
        assertFalse(materialBranch.contains("中直定理"), materialBranch);
    }

    @Test
    @DisplayName("用户选择仍搜原词时关闭纠错，原样召回和高亮")
    void explicitOriginalSearchBypassesCorrection() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());

        SearchResponse response = service.search(1L, "中直定理", "ALL", "ALL",
                null, "relevance", null, 20, false);

        verify(correctionService, never()).correct(anyString(), anyString());
        assertNull(response.suggestion());
        assertEquals("中直定理", response.effectiveQuery());
        assertFalse(response.autoCorrected());
    }

    @Test
    @DisplayName("term suggester 的纠错词会自动重查，而不是只给一句提示")
    void spellSuggestionAutomaticallyRerunsQuery() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(correctionService.correct("极线", "ALL")).thenReturn(null);
        int[] searches = {0};
        when(client.search(anyString(), anyMap())).thenAnswer(invocation -> {
            Map<String, Object> body = invocation.getArgument(1);
            if (body.containsKey("suggest")) {
                return objectMapper.readTree("""
                        {"suggest":{"spell":[{"options":[{"text":"极限"}]}]}}
                        """);
            }
            return searches[0]++ == 0 ? emptyResponse() : twoHitResponse();
        });

        SearchResponse response = service.search(1L, "极线", "ALL", "ALL",
                null, "relevance", null, 20);

        assertFalse(response.items().isEmpty());
        assertEquals("极限", response.suggestion());
        assertEquals("极限", response.effectiveQuery());
        assertTrue(response.autoCorrected());
        verify(client, times(3)).search(anyString(), anyMap());
    }

    @Test
    @DisplayName("词表纠错没命中且 0 结果时才走 ES term suggester 兜底")
    void fallsBackToTermSuggesterWhenNoHits() throws Exception {
        when(client.aliasIndices(anyString())).thenReturn(Set.of("idx_v1"));
        when(client.search(anyString(), anyMap())).thenReturn(emptyResponse());
        when(correctionService.correct("极线", "ALL")).thenReturn(null);

        SearchResponse response = service.search(1L, "极线", "LECTURE", "ALL",
                null, "relevance", null, 20);

        assertTrue(response.items().isEmpty());
        // term suggester 也打的是 client.search，这里只确认没有因为纠错服务返回 null 抛错
        assertNull(response.suggestion());
    }

    private JsonNode emptyResponse() throws Exception {
        return objectMapper.readTree("{\"hits\":{\"hits\":[]}}");
    }

    private JsonNode twoHitResponse() throws Exception {
        return objectMapper.readTree("""
                {"hits":{"hits":[
                  {"_score":1.2,"_source":{"id":"material-1-1","resultType":"LECTURE","title":"极限",
                   "content":"极限的定义","subjectCode":"MATH1","updatedAt":"1700000000000"},
                   "highlight":{"title":["<em>极限</em>"]},"sort":[1.2,1700000000000,"material-1-1"]},
                  {"_score":1.1,"_source":{"id":"question-2","resultType":"QUESTION","stem":"求极限",
                   "questionId":2,"updatedAt":"1700000000000"},
                   "sort":[1.1,1700000000000,"question-2"]}
                ]}}
                """);
    }
}
