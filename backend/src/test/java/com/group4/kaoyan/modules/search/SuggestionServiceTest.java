package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.entity.SearchHistory;
import com.group4.kaoyan.modules.search.mapper.SearchHistoryMapper;
import com.group4.kaoyan.modules.search.service.SearchService;
import com.group4.kaoyan.modules.search.service.SuggestionService;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("搜索联想")
class SuggestionServiceTest {

    private SearchHistoryMapper historyMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private KnowledgePointAliasMapper aliasMapper;
    private DocumentMapper documentMapper;
    private SearchService searchService;
    private SearchProperties properties;
    private SuggestionService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KnowledgePoint.class, KnowledgePointAlias.class,
                KbDocument.class, SearchHistory.class);
        historyMapper = mock(SearchHistoryMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        aliasMapper = mock(KnowledgePointAliasMapper.class);
        documentMapper = mock(DocumentMapper.class);
        searchService = mock(SearchService.class);
        properties = new SearchProperties();
        service = new SuggestionService(historyMapper, knowledgePointMapper, aliasMapper,
                documentMapper, searchService, properties);
    }

    @Test
    @DisplayName("最近搜索 → 知识点 → 文档，按固定顺序且去重")
    void suggestionOrderAndDedup() {
        SearchHistory recent = new SearchHistory();
        recent.setKeyword("极限");
        recent.setCreatedAt(LocalDateTime.now());
        when(historyMapper.selectRecent(anyLong(), anyString(), anyInt())).thenReturn(List.of(recent));

        KnowledgePoint point = new KnowledgePoint();
        point.setId(9L);
        point.setName("极限");
        point.setSubject("数学一");
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(point));
        when(aliasMapper.selectList(any())).thenReturn(List.of());

        KbDocument doc = new KbDocument();
        doc.setId(3L);
        doc.setOriginalFilename("极限讲义.pdf");
        doc.setSubject("数学一");
        when(documentMapper.selectList(any())).thenReturn(List.of(doc));
        when(historyMapper.selectHot(any(), anyString(), anyInt())).thenReturn(List.of());

        SuggestionResponse response = service.suggest(1L, "极限", "ALL");

        assertEquals(3, response.items().size());
        assertEquals(SearchConstants.KIND_RECENT_SEARCH, response.items().get(0).kind());
        assertEquals(SearchConstants.KIND_KNOWLEDGE_POINT, response.items().get(1).kind());
        assertEquals(9L, response.items().get(1).knowledgePointId());
        assertEquals(SearchConstants.KIND_DOCUMENT, response.items().get(2).kind());
        assertEquals(3L, response.items().get(2).docId());
        assertEquals("极限讲义", response.items().get(2).text());
    }

    @Test
    @DisplayName("前面没有联想时才补拼写纠正，正确关键词不做纠正")
    void correctionOnlyWhenEmpty() {
        when(historyMapper.selectRecent(anyLong(), anyString(), anyInt())).thenReturn(List.of());
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of());
        when(aliasMapper.selectList(any())).thenReturn(List.of());
        when(documentMapper.selectList(any())).thenReturn(List.of());
        when(historyMapper.selectHot(any(), anyString(), anyInt())).thenReturn(List.of());
        when(searchService.spellSuggestion("极线", SearchConstants.TYPE_ALL)).thenReturn("极限");

        SuggestionResponse response = service.suggest(1L, "极线", "ALL");

        assertEquals(1, response.items().size());
        assertEquals(SearchConstants.KIND_CORRECTION, response.items().get(0).kind());
        assertEquals("极限", response.items().get(0).text());
    }

    @Test
    @DisplayName("联想上限截断到配置值")
    void limitRespected() {
        properties.setMaxSuggestions(2);
        SearchHistory h1 = new SearchHistory();
        h1.setKeyword("a");
        SearchHistory h2 = new SearchHistory();
        h2.setKeyword("b");
        SearchHistory h3 = new SearchHistory();
        h3.setKeyword("c");
        when(historyMapper.selectRecent(anyLong(), anyString(), anyInt()))
                .thenReturn(List.of(h1, h2, h3));
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of());
        when(aliasMapper.selectList(any())).thenReturn(List.of());
        when(documentMapper.selectList(any())).thenReturn(List.of());
        when(historyMapper.selectHot(any(), anyString(), anyInt())).thenReturn(List.of());

        SuggestionResponse response = service.suggest(1L, "", "ALL");

        assertEquals(2, response.items().size());
    }
}
