package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("中文错字纠正（受控词表 + 编辑距离）")
class SearchCorrectionServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ElasticsearchSearchClient client;
    private SearchCorrectionService service;

    @BeforeEach
    void setUp() {
        client = mock(ElasticsearchSearchClient.class);
        SearchProperties properties = new SearchProperties();
        service = new SearchCorrectionService(client, properties);
    }

    @Test
    @DisplayName("中直定理 → 中值定理：从“拉格朗日中值定理”里切出等长窗口")
    void picksWindowFromKnowledgePointName() {
        String picked = SearchCorrectionService.pick("中直定理",
                List.of(term("拉格朗日中值定理", true, 20)));

        assertEquals("中值定理", picked);
    }

    @Test
    @DisplayName("正确关键词不纠正：原词在词表里已经出现")
    void correctKeywordIsNotCorrected() {
        assertNull(SearchCorrectionService.pick("中值定理",
                List.of(term("拉格朗日中值定理", true, 20))));
        assertNull(SearchCorrectionService.pick("二重积分",
                List.of(term("二重积分", true, 12), term("二重积分的计算", false, 3))));
    }

    @Test
    @DisplayName("只做等长替换：“全概率”不会被掰成“全概率公”")
    void incompleteWordIsNotRewritten() {
        assertNull(SearchCorrectionService.pick("全概率",
                List.of(term("全概率公式", false, 6))));
    }

    @Test
    @DisplayName("太短的词不纠错，避免两个字被无限联想")
    void shortKeywordIgnored() {
        assertNull(SearchCorrectionService.pick("极限",
                List.of(term("极限的定义", true, 10))));
        assertNull(service.correct("中值", "ALL"));
    }

    @Test
    @DisplayName("索引里混进错字词条时，支持度更高的正确写法胜出")
    void typoTermDoesNotWin() {
        String picked = SearchCorrectionService.pick("中直定理", List.of(
                term("中直定理", true, 1),
                term("拉格朗日中值定理", true, 20)));

        assertEquals("中值定理", picked);
    }

    @Test
    @DisplayName("相邻换位也算一次编辑")
    void transpositionCountsAsOneEdit() {
        assertEquals("中值定理", SearchCorrectionService.pick("中定值理",
                List.of(term("中值定理", true, 5))));
    }

    @Test
    @DisplayName("单字替换与换位的判定")
    void singleEditDetection() {
        assertTrue(SearchCorrectionService.isSingleEdit("中值定理", "中直定理"));
        assertTrue(SearchCorrectionService.isSingleEdit("中定值理", "中值定理"));
        assertFalse(SearchCorrectionService.isSingleEdit("中值定理", "中值定"));
        // 连续两处替换不算一次编辑，不能拿它当错字容错
        assertFalse(SearchCorrectionService.isSingleEdit("线性表单", "线性结构"));
    }

    @Test
    @DisplayName("词表来自 ES 聚合：知识点名 + 标题，按科目过滤，结果缓存")
    void vocabularyFromAggregations() throws Exception {
        when(client.isEnabled()).thenReturn(true);
        when(client.search(eq("kaoyan_material_read"), anyMap())).thenReturn(objectMapper.readTree("""
                {"aggregations":{
                  "kp":{"buckets":[{"key":"拉格朗日中值定理","doc_count":20}]},
                  "title":{"buckets":[{"key":"二重积分","doc_count":3}]}}}
                """));
        when(client.search(eq("kaoyan_question_read"), anyMap())).thenReturn(objectMapper.readTree("""
                {"aggregations":{"kp":{"buckets":[{"key":"中值定理","doc_count":4}]}}}
                """));

        assertEquals("中值定理", service.correct("中直定理", "MATH1"));
        assertEquals("中值定理", service.correct("中直定理", "MATH1"));

        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        // 第二次直接命中缓存，只应打过一次资料索引
        verify(client).search(eq("kaoyan_material_read"), body.capture());
        assertTrue(body.getValue().toString().contains("knowledgePointNames.keyword"));
        assertTrue(body.getValue().toString().contains("MATH1"));
    }

    @Test
    @DisplayName("ES 不可用时纠错直接为空，不抛异常")
    void degradesWhenEsUnavailable() {
        when(client.isEnabled()).thenReturn(true);
        when(client.search(anyString(), anyMap())).thenThrow(new RuntimeException("connection refused"));

        assertNull(service.correct("中直定理", "ALL"));
    }

    private static SearchCorrectionService.Term term(String text, boolean kp, long count) {
        return new SearchCorrectionService.Term(text, kp, count);
    }
}