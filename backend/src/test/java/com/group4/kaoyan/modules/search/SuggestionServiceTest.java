package com.group4.kaoyan.modules.search;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.service.SearchCorrectionService;
import com.group4.kaoyan.modules.search.service.SearchService;
import com.group4.kaoyan.modules.search.service.SuggestionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("搜索联想（ES completion suggester）")
class SuggestionServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ElasticsearchSearchClient client;
    private SearchService searchService;
    private SearchProperties properties;
    private SuggestionService service;
    private SearchCorrectionService correctionService;

    @BeforeEach
    void setUp() {
        client = mock(ElasticsearchSearchClient.class);
        searchService = mock(SearchService.class);
        properties = new SearchProperties();
        correctionService = mock(SearchCorrectionService.class);
        service = new SuggestionService(client, searchService, correctionService, properties);
        when(client.isEnabled()).thenReturn(true);
    }

    @Test
    @DisplayName("内容联想走 completion：前缀查询打在两个读别名，kind 与 payload 全部还原")
    void completionQueryHitsAliases() throws Exception {
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"二重","offset":0,"length":2,"options":[
                  {"text":"二重积分的计算","_source":{"title":"二重积分的计算","docId":3,
                    "subjectCode":"MATH1","knowledgePointNames":["二重积分"],
                    "knowledgePointIds":[7]}},
                  {"text":"二重积分","_source":{"title":"二重积分讲义","docId":3,
                    "subjectCode":"MATH1","knowledgePointNames":["二重积分"],
                    "knowledgePointIds":[7]}}
                ]}]}}
                """));

        SuggestionResponse response = service.suggest(1L, "二重", "ALL");

        assertEquals(2, response.items().size());
        assertEquals(SearchConstants.KIND_DOCUMENT, response.items().get(0).kind());
        assertEquals(3L, response.items().get(0).docId());
        assertEquals(SearchConstants.KIND_KNOWLEDGE_POINT, response.items().get(1).kind());
        assertEquals(7L, response.items().get(1).knowledgePointId());

        ArgumentCaptor<String> indices = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        // ALL 模式会先发一条 subjectCode 聚合查询（补齐索引里实际存在的科目码），再发 completion 查询
        verify(client, atLeastOnce()).search(indices.capture(), body.capture());
        int completionCall = completionCallIndex(body.getAllValues());
        assertEquals("kaoyan_material_read,kaoyan_question_read",
                indices.getAllValues().get(completionCall));
        Map<String, Object> completionBody = body.getAllValues().get(completionCall);
        Map<?, ?> items = (Map<?, ?>) completionBody.get("suggest");
        Map<?, ?> entry = (Map<?, ?>) items.get("items");
        assertEquals("二重", entry.get("prefix"));
        assertEquals("suggest", ((Map<?, ?>) entry.get("completion")).get("field"));
        assertEquals(List.of("MATH1", "CS408"),
                ((Map<?, ?>) ((Map<?, ?>) entry.get("completion")).get("contexts")).get("subject"));
        assertFalse(completionBody.toString().contains("LIKE"));
    }

    @Test
    @DisplayName("联想项高亮用户输入的前缀，其余部分原样")
    void suggestionHighlightsPrefix() throws Exception {
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"二重","options":[
                  {"text":"二重积分的计算","_source":{"title":"二重积分的计算","docId":3,
                    "knowledgePointNames":["二重积分"],"knowledgePointIds":[7]}}
                ]}]}}
                """));

        SuggestionResponse response = service.suggest(1L, "二重", "ALL");

        assertEquals("<em>二重</em>积分的计算", response.items().get(0).highlight());
        assertEquals("二重积分的计算", response.items().get(0).text());
    }

    @Test
    @DisplayName("科目参数大小写/空白先归一再用于 contexts 与纠错词表")
    void subjectNormalizedBeforeQuery() throws Exception {
        when(client.search(anyString(), anyMap()))
                .thenReturn(objectMapper.readTree("{\"suggest\":{\"items\":[]}}"));

        service.suggest(1L, "栈", "math1");
        service.suggest(1L, "栈", "  ");

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client, atLeastOnce()).search(anyString(), body.capture());
        List<Map<String, Object>> completionBodies = body.getAllValues().stream()
                .filter(candidate -> candidate.containsKey("suggest"))
                .toList();
        assertEquals(2, completionBodies.size());
        Map<?, ?> first = (Map<?, ?>) ((Map<?, ?>) completionBodies.get(0)
                .get("suggest")).get("items");
        assertEquals(List.of("MATH1"),
                ((Map<?, ?>) ((Map<?, ?>) first.get("completion")).get("contexts")).get("subject"));
        Map<?, ?> second = (Map<?, ?>) ((Map<?, ?>) completionBodies.get(1)
                .get("suggest")).get("items");
        assertEquals(List.of("MATH1", "CS408"),
                ((Map<?, ?>) ((Map<?, ?>) second.get("completion")).get("contexts")).get("subject"));
        verify(correctionService).correct("栈", "MATH1");
        verify(correctionService).correct("栈", "ALL");
    }

    @Test
    @DisplayName("关键词在中间也能高亮，找不到时只转义不加 <em>")
    void emphasizeFallsBackToMiddleMatch() {
        assertEquals("求<em>极限</em>的值", SuggestionService.emphasize("求极限的值", "极限"));
        assertEquals("无关内容", SuggestionService.emphasize("无关内容", "极限"));
        assertEquals("a &lt;b&gt;", SuggestionService.emphasize("a <b>", ""));
    }

    @Test
    @DisplayName("科目筛选按 payload 过滤，不相关科目不返回")
    void subjectFilterUsesPayload() throws Exception {
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"栈","options":[
                  {"text":"栈的定义","_source":{"subjectCode":"CS408",
                    "knowledgePointNames":["栈的定义"],"knowledgePointIds":[11]}},
                  {"text":"栈与极限","_source":{"subjectCode":"MATH1",
                    "knowledgePointNames":["栈与极限"],"knowledgePointIds":[12]}}
                ]}]}}
                """));

        SuggestionResponse response = service.suggest(1L, "栈", "MATH1");

        assertEquals(1, response.items().size());
        assertEquals(12L, response.items().get(0).knowledgePointId());

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(client).search(anyString(), body.capture());
        Map<?, ?> entry = (Map<?, ?>) ((Map<?, ?>) body.getValue().get("suggest")).get("items");
        assertEquals(List.of("MATH1"),
                ((Map<?, ?>) ((Map<?, ?>) entry.get("completion")).get("contexts")).get("subject"));
    }

    @Test
    @DisplayName("ES 不可用时不把历史词塞进内容联想，也不抛异常")
    void degradesWhenEsFails() throws Exception {
        when(client.search(anyString(), anyMap())).thenThrow(new RuntimeException("connection refused"));

        SuggestionResponse response = service.suggest(1L, "极限", "ALL");

        assertEquals(0, response.items().size());
    }

    @Test
    @DisplayName("ES 关闭时直接跳过 completion，不伪造内容联想")
    void skipsCompletionWhenDisabled() {
        when(client.isEnabled()).thenReturn(false);

        SuggestionResponse response = service.suggest(1L, "拉格", "ALL");

        assertEquals(0, response.items().size());
        verify(client, never()).search(anyString(), anyMap());
    }

    @Test
    @DisplayName("前面没有联想时才补拼写纠正，正确关键词不做纠正")
    void correctionOnlyWhenEmpty() throws Exception {
        when(client.search(anyString(), anyMap()))
                .thenReturn(objectMapper.readTree("{\"suggest\":{\"items\":[]}}"));
        when(searchService.spellSuggestion("极线", SearchConstants.TYPE_ALL)).thenReturn("极限");

        SuggestionResponse response = service.suggest(1L, "极线", "ALL");

        assertEquals(1, response.items().size());
        assertEquals(SearchConstants.KIND_CORRECTION, response.items().get(0).kind());
        assertEquals("极限", response.items().get(0).text());
    }

    @Test
    @DisplayName("错字：纠错词作为普通建议追加，不含用户原词时不高亮，错字回显被过滤")
    void correctionSuggestionIsPlainAndTypoEchoFiltered() throws Exception {
        when(correctionService.correct("中直定理", "ALL")).thenReturn("中值定理");
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"中直定理","options":[
                  {"text":"中直定理","_source":{"title":"中直定理","docId":9,
                    "subjectCode":"MATH1","knowledgePointNames":["中直定理"],
                    "knowledgePointIds":[19]}}
                ]}]}}
                """));

        SuggestionResponse response = service.suggest(1L, "中直定理", "ALL");

        assertEquals(1, response.items().size());
        SuggestionResponse.SuggestionItem correction = response.items().get(0);
        assertEquals(SearchConstants.KIND_CORRECTION, correction.kind());
        assertEquals("中值定理", correction.text());
        assertEquals("中值定理", correction.highlight());
    }

    @Test
    @DisplayName("字面匹配的搜索建议排在纠错词前，并只高亮用户输入的中直定理")
    void literalSuggestionComesBeforeFuzzyCorrection() throws Exception {
        when(correctionService.correct("中直定理", "ALL")).thenReturn("中值定理");
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"中直定理","options":[
                  {"text":"中直定理公式","_source":{"title":"中直定理公式","docId":9,
                    "subjectCode":"MATH1"}}
                ]}]}}"""));

        SuggestionResponse response = service.suggest(1L, "中直定理", "ALL");

        assertEquals(2, response.items().size());
        assertEquals("中直定理公式", response.items().get(0).text());
        assertEquals("<em>中直定理</em>公式", response.items().get(0).highlight());
        assertEquals(SearchConstants.KIND_CORRECTION, response.items().get(1).kind());
        assertEquals("中值定理", response.items().get(1).highlight());
    }

    @Test
    @DisplayName("联想上限截断到配置值")
    void limitRespected() throws Exception {
        properties.setMaxSuggestions(2);
        when(client.search(anyString(), anyMap())).thenReturn(objectMapper.readTree("""
                {"suggest":{"items":[{"text":"极","options":[
                  {"text":"极限一","_source":{"title":"极限一","knowledgePointNames":["极限一"],"knowledgePointIds":[1]}},
                  {"text":"极限二","_source":{"title":"极限二","knowledgePointNames":["极限二"],"knowledgePointIds":[2]}},
                  {"text":"极限三","_source":{"title":"极限三","knowledgePointNames":["极限三"],"knowledgePointIds":[3]}}
                ]}]}}
                """));

        SuggestionResponse response = service.suggest(1L, "极", "ALL");

        assertEquals(2, response.items().size());
        assertEquals("极限一", response.items().get(0).text());
    }

    private static int completionCallIndex(List<Map<String, Object>> bodies) {
        for (int index = 0; index < bodies.size(); index++) {
            if (bodies.get(index).containsKey("suggest")) {
                return index;
            }
        }
        throw new AssertionError("没有发出 completion 查询：" + bodies);
    }
}
