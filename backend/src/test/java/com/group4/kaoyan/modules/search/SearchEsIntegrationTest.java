package com.group4.kaoyan.modules.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import com.group4.kaoyan.modules.search.dto.SearchResponse;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.service.SearchHistoryService;
import com.group4.kaoyan.modules.search.service.SearchIndexDocumentFactory;
import com.group4.kaoyan.modules.search.service.SearchCorrectionService;
import com.group4.kaoyan.modules.search.service.SearchIndexService;
import com.group4.kaoyan.modules.search.service.SearchService;
import com.group4.kaoyan.modules.search.service.SuggestionService;
import com.group4.kaoyan.modules.search.mapper.SearchHistoryMapper;
import com.group4.kaoyan.modules.school.service.SchoolSearchIndexService;
import org.apache.http.HttpHost;
import org.elasticsearch.client.RestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 真实 ES 8.15.3 + IK 联调：建 mapping、灌数据、切别名、中文检索/高亮/筛选/游标。
 * 默认不跑；设置 SEARCH_ES_IT=true 且本机 9200 有 ES 时执行。
 */
@EnabledIfEnvironmentVariable(named = "SEARCH_ES_IT", matches = "true")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("ES+IK 真实联调")
class SearchEsIntegrationTest {

    private RestClient restClient;
    private SearchProperties properties;
    private ElasticsearchSearchClient client;
    private SearchIndexService indexService;
    private SearchService searchService;
    private SuggestionService suggestionService;
    private SearchCorrectionService correctionService;

    @BeforeAll
    void setUp() {
        restClient = RestClient.builder(new HttpHost("localhost", 9200, "http")).build();
        properties = new SearchProperties();
        properties.setMaterialAlias("it_material_read");
        properties.setMaterialWriteAlias("it_material_write");
        properties.setQuestionAlias("it_question_read");
        properties.setQuestionWriteAlias("it_question_write");
        properties.setMaterialIndexPrefix("it_material");
        properties.setQuestionIndexPrefix("it_question");

        ObjectMapper objectMapper = new ObjectMapper();
        client = new ElasticsearchSearchClient(restClient, properties, objectMapper);
        SearchIndexDocumentFactory factory = fakeFactory();
        indexService = new SearchIndexService(factory, client, properties,
                mock(SchoolSearchIndexService.class));
        correctionService = new SearchCorrectionService(client, properties);
        searchService = new SearchService(client, properties, objectMapper,
                mock(SearchHistoryService.class), correctionService);
        suggestionService = new SuggestionService(client, searchService, correctionService, properties);
        // 每次联调都从当前 mapping 重建一次，避免复用上一轮旧结构（例如题目索引早期没有 id）
        indexService.reindex(new ReindexRequest("ALL", null, null, null));
    }

    @AfterAll
    void tearDown() throws Exception {
        if (restClient != null) {
            restClient.close();
        }
    }

    @Test
    @DisplayName("全量版本化重建 ALL，读写别名都指向新索引")
    void reindexAllAndAliasesReady() {
        ReindexResult result = indexService.reindex(new ReindexRequest("ALL", null, null, null));

        assertEquals("ALL", result.target());
        assertEquals(7, result.indexedCount());
        assertFalse(client.aliasIndices("it_material_read").isEmpty());
        assertFalse(client.aliasIndices("it_question_read").isEmpty());
        assertEquals(client.aliasIndices("it_material_read"), client.aliasIndices("it_material_write"));
        assertEquals(client.aliasIndices("it_question_read"), client.aliasIndices("it_question_write"));
    }

    @Test
    @DisplayName("五个验收关键词都能命中，且返回 <em> 高亮")
    void fiveKeywordsHitWithHighlight() {
        ensureReindexed();
        for (String keyword : List.of("拉格朗日中值定理", "二重积分", "全概率公式", "二次型", "极限")) {
            SearchResponse response = searchService.search(1L, keyword, "ALL", "ALL",
                    null, "relevance", null, 10);
            assertFalse(response.items().isEmpty(), "关键词未命中：" + keyword);
            assertTrue(response.items().stream().anyMatch(item ->
                    item.titleHighlight() != null && item.titleHighlight().contains("<em>")),
                    "缺少高亮：" + keyword);
        }
    }

    @Test
    @DisplayName("每个验收关键词的每一条结果都至少有一处 <em>")
    void everyItemHasEmForAcceptanceKeywords() {
        ensureReindexed();
        for (String keyword : List.of("拉格朗日中值定理", "二重积分", "全概率公式", "二次型", "极限")) {
            SearchResponse response = searchService.search(1L, keyword, "ALL", "ALL",
                    null, "relevance", null, 10);
            assertFalse(response.items().isEmpty(), "关键词未命中：" + keyword);
            for (SearchResponse.SearchItem item : response.items()) {
                boolean highlighted = item.titleHighlight().contains("<em>")
                        || (item.snippet() != null && item.snippet().contains("<em>"))
                        || item.knowledgePointHighlights().stream().anyMatch(h -> h.contains("<em>"));
                assertTrue(highlighted, "结果缺高亮：" + keyword + " / " + item.title());
            }
        }
    }

    @Test
    @DisplayName("联想走 completion suggester：前缀命中知识点/资料标题，并带 <em> 前缀与 payload")
    void completionSuggestionFromEs() {
        ensureReindexed();
        SuggestionResponse response = suggestionService.suggest(1L, "拉格朗日", "ALL");

        assertFalse(response.items().isEmpty(), "completion 未返回联想");
        SuggestionResponse.SuggestionItem doc = response.items().stream()
                .filter(item -> SearchConstants.KIND_DOCUMENT.equals(item.kind()))
                .findFirst().orElseThrow();
        assertEquals("拉格朗日中值定理", doc.text());
        assertEquals("<em>拉格朗日</em>中值定理", doc.highlight());
        assertNotNull(doc.docId());
        assertEquals("MATH1", doc.subjectCode());
    }

    @Test
    @DisplayName("按科目浏览：无关键词也能列出该科目资料")
    void browseBySubjectWithoutKeyword() {
        ensureReindexed();
        SearchResponse response = searchService.search(1L, "", "LECTURE", "MATH1",
                null, "updatedAt", null, 20);

        assertEquals(5, response.items().size());
        assertTrue(response.items().stream().allMatch(item -> "MATH1".equals(item.subjectCode())));
    }

    @Test
    @DisplayName("类型/科目/知识点筛选与题目索引隔离")
    void filtersAndQuestionIndex() {
        ensureReindexed();
        SearchResponse question = searchService.search(1L, "二次型", "QUESTION", "MATH1",
                null, "relevance", null, 10);
        assertTrue(question.items().stream().allMatch(i -> "QUESTION".equals(i.resultType())));
        assertTrue(question.items().stream().anyMatch(i -> i.questionId() != null));

        SearchResponse lecture = searchService.search(1L, "二次型", "LECTURE", "MATH1",
                null, "relevance", null, 10);
        assertTrue(lecture.items().stream().allMatch(i -> i.docId() != null));
        assertTrue(lecture.items().stream().noneMatch(i -> i.questionId() != null));

        SearchResponse kp = searchService.search(1L, "积分", "ALL", "MATH1",
                201L, "relevance", null, 10);
        assertFalse(kp.items().isEmpty());
        assertEquals(1, kp.items().size());
        assertEquals(2L, kp.items().get(0).docId());
    }

    @Test
    @DisplayName("search_after 游标翻页不重复、不丢结果")
    void searchAfterPagination() {
        ensureReindexed();
        SearchResponse first = searchService.search(1L, "极限", "ALL", "ALL",
                null, "updatedAt", null, 1);
        assertTrue(first.hasMore());
        assertNotNull(first.nextCursor());
        SearchResponse second = searchService.search(1L, "极限", "ALL", "ALL",
                null, "updatedAt", first.nextCursor(), 1);
        assertFalse(second.items().isEmpty());
        assertFalse(first.items().get(0).id().equals(second.items().get(0).id()));
    }

    @Test
    @DisplayName("错字：纠正词直接参与召回，并把连续短语作为一个高亮片段")
    void typoCorrectionEvenWhenHitsExist() {
        ensureReindexed();
        SearchResponse response = searchService.search(1L, "中直定理", "ALL", "ALL",
                null, "relevance", null, 10);

        assertEquals("中值定理", response.suggestion());
        assertEquals("中值定理", response.effectiveQuery());
        assertTrue(response.autoCorrected());
        assertFalse(response.items().isEmpty());
        assertTrue(response.items().stream().anyMatch(item ->
                item.titleHighlight().contains("<em>中值定理</em>")
                        || item.knowledgePointHighlights().contains("<em>中值定理</em>")));
    }

    @Test
    @DisplayName("错字：正确关键词不会被纠正")
    void correctKeywordIsNotCorrected() {
        ensureReindexed();
        assertNull(searchService.search(1L, "二重积分", "ALL", "ALL",
                null, "relevance", null, 10).suggestion());
        assertNull(searchService.search(1L, "拉格朗日中值定理", "ALL", "ALL",
                null, "relevance", null, 10).suggestion());
    }

    @Test
    @DisplayName("错字：联想第一条就是纠正项，并把改动的字标出来")
    void suggestionPutsCorrectionFirst() {
        ensureReindexed();
        SuggestionResponse response = suggestionService.suggest(1L, "中直定理", "ALL");

        assertFalse(response.items().isEmpty(), "联想为空");
        SuggestionResponse.SuggestionItem first = response.items().get(0);
        assertEquals(SearchConstants.KIND_CORRECTION, first.kind());
        assertEquals("中值定理", first.text());
        assertEquals("中值定理", first.highlight());
        assertTrue(response.items().stream().noneMatch(item -> "中直定理".equals(item.text())),
                "与输入相同的条目不应出现在联想里");
    }

    private void ensureReindexed() {
        if (client.aliasIndices("it_material_read").isEmpty()
                || client.aliasIndices("it_question_read").isEmpty()) {
            indexService.reindex(new ReindexRequest("ALL", null, null, null));
        }
    }

    private SearchIndexDocumentFactory fakeFactory() {
        SearchIndexDocumentFactory factory = mock(SearchIndexDocumentFactory.class);
        List<SearchIndexDocumentFactory.IndexDoc> materials = new ArrayList<>();
        materials.add(material(1L, 11L, "拉格朗日中值定理", "拉格朗日中值定理：若函数在闭区间连续、开区间可导，则存在一点导数为零。",
                "极限", 101L));
        materials.add(material(2L, 12L, "二重积分", "二重积分化为累次积分，先对 y 积分再对 x 积分。",
                "积分", 201L));
        materials.add(material(3L, 13L, "全概率公式", "全概率公式把复杂事件分解为互斥完备事件组上的条件概率之和。",
                "概率", 301L));
        materials.add(material(4L, 14L, "二次型", "二次型通过正交变换化为标准形，惯性定理说明正负惯性指数不变。",
                "线代", 401L));
        materials.add(material(5L, 15L, "极限", "极限是数列或函数无限趋近某个确定值的描述，是微积分的基础。",
                "极限", 101L));

        Map<String, Object> q1 = question(6L, "求二次型矩阵的特征值", "二次型", 401L);
        Map<String, Object> q2 = question(7L, "求函数极限", "极限", 101L);
        Question question1 = new Question();
        question1.setId(6L);
        Question question2 = new Question();
        question2.setId(7L);

        org.mockito.Mockito.when(factory.materialDocs(null, null)).thenReturn(materials);
        org.mockito.Mockito.when(factory.publishedQuestions(null))
                .thenReturn(List.of(question1, question2));
        org.mockito.Mockito.when(factory.questionDoc(question1))
                .thenReturn(new SearchIndexDocumentFactory.IndexDoc("question-6", q1));
        org.mockito.Mockito.when(factory.questionDoc(question2))
                .thenReturn(new SearchIndexDocumentFactory.IndexDoc("question-7", q2));
        org.mockito.Mockito.when(factory.publishedQuestions(6L)).thenReturn(List.of(question1));
        org.mockito.Mockito.when(factory.publishedQuestions(7L)).thenReturn(List.of(question2));
        return factory;
    }

    private SearchIndexDocumentFactory.IndexDoc material(Long docId, Long chunkId, String title,
                                                         String content, String chapter, Long kpId) {
        Map<String, Object> source = new LinkedHashMap<>();
        String id = "material-" + docId + "-" + chunkId;
        source.put("id", id);
        source.put("kbId", 1L);
        source.put("docId", docId);
        source.put("chunkId", chunkId);
        source.put("title", title);
        source.put("content", content);
        source.put("subjectCode", "MATH1");
        source.put("subjectName", "数学一");
        source.put("docType", "LECTURE");
        source.put("resultType", "LECTURE");
        source.put("knowledgePointIds", List.of(kpId));
        source.put("knowledgePointNames", List.of(chapter));
        source.put("suggest", List.of(
                Map.of("input", List.of(chapter), "weight", 100,
                        "contexts", Map.of("subject", List.of("MATH1"))),
                Map.of("input", List.of(title), "weight", 60,
                        "contexts", Map.of("subject", List.of("MATH1")))));
        source.put("pageNo", 1);
        source.put("chapter", chapter);
        source.put("publishStatus", "PUBLISHED");
        source.put("updatedAt", LocalDateTime.now().toString());
        return new SearchIndexDocumentFactory.IndexDoc(id, source);
    }

    private Map<String, Object> question(Long id, String stem, String kpName, Long kpId) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("id", "question-" + id);
        source.put("questionId", id);
        source.put("questionCode", "IT_Q_" + id);
        source.put("stem", stem);
        source.put("subjectCode", "MATH1");
        source.put("subjectName", "数学一");
        source.put("type", "SINGLE_CHOICE");
        source.put("difficulty", "MEDIUM");
        source.put("difficultyRank", 2);
        source.put("knowledgePointIds", List.of(kpId));
        source.put("knowledgePointNames", List.of(kpName));
        source.put("suggest", List.of(
                Map.of("input", List.of(kpName), "weight", 100,
                        "contexts", Map.of("subject", List.of("MATH1")))));
        source.put("reviewStatus", "APPROVED");
        source.put("publishStatus", "PUBLISHED");
        source.put("resultType", "QUESTION");
        source.put("updatedAt", LocalDateTime.now().toString());
        return source;
    }
}
