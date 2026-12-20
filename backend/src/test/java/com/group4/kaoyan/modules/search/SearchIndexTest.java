package com.group4.kaoyan.modules.search;

import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.client.SearchUnavailableException;
import com.group4.kaoyan.modules.search.dto.ReindexRequest;
import com.group4.kaoyan.modules.search.dto.ReindexResult;
import com.group4.kaoyan.modules.search.service.SearchIndexDocumentFactory;
import com.group4.kaoyan.modules.search.service.SearchIndexService;
import com.group4.kaoyan.modules.school.service.SchoolSearchIndexService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("搜索索引重建与增量同步")
class SearchIndexTest {

    private SearchIndexDocumentFactory factory;
    private ElasticsearchSearchClient client;
    private SearchProperties properties;
    private SchoolSearchIndexService schoolSearchIndexService;
    private SearchIndexService service;

    @BeforeEach
    void setUp() {
        factory = mock(SearchIndexDocumentFactory.class);
        client = mock(ElasticsearchSearchClient.class);
        properties = new SearchProperties();
        schoolSearchIndexService = mock(SchoolSearchIndexService.class);
        service = new SearchIndexService(factory, client, properties, schoolSearchIndexService);
    }

    @Test
    @DisplayName("全量重建写时间戳新索引、校验条数后原子切换读写别名")
    void versionedRebuildSwitchesAliases() {
        var docs = List.of(doc("material-1-1"), doc("material-1-2"));
        when(factory.materialDocs(null, null)).thenReturn(docs);
        when(client.count(anyString())).thenReturn(2L);
        when(client.aliasIndices(anyString())).thenReturn(Set.of("kaoyan_material_v20260101_000000"));

        ReindexResult result = service.reindex(new ReindexRequest("MATERIAL", null, null, null));

        ArgumentCaptor<String> indexName = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> mapping = ArgumentCaptor.forClass(String.class);
        verify(client).createIndex(indexName.capture(), mapping.capture());
        assertTrue(indexName.getValue().startsWith("kaoyan_material_v"));
        assertTrue(mapping.getValue().contains("\"ik_max_word\""));
        assertTrue(mapping.getValue().contains("\"content\""));
        assertTrue(mapping.getValue().contains("\"dynamic\": \"strict\""));

        ArgumentCaptor<String> switched = ArgumentCaptor.forClass(String.class);
        verify(client).switchAliases(eq("kaoyan_material_read"), eq("kaoyan_material_write"),
                switched.capture(), anySet(), anySet());
        assertEquals(indexName.getValue(), switched.getValue());
        assertEquals(2, result.indexedCount());
        assertEquals("MATERIAL", result.target());
        assertEquals("kaoyan_material_read", result.readAlias());
        verify(client, never()).deleteIndex(anyString());
    }

    @Test
    @DisplayName("资料索引重建会把院校文档一起写入新索引，不会因切别名丢失院校检索")
    void materialRebuildIncludesSchoolDocs() {
        when(factory.materialDocs(null, null)).thenReturn(List.of(doc("material-1-1")));
        when(schoolSearchIndexService.buildDocs()).thenReturn(List.of(
                new SearchIndexDocumentFactory.IndexDoc("school:1",
                        Map.of("id", "school:1", "docId", 1, "title", "四川大学", "docType", "SCHOOL"))));
        when(client.count(anyString())).thenReturn(2L);
        when(client.aliasIndices(anyString())).thenReturn(Set.of("kaoyan_material_v20260101_000000"));

        ReindexResult result = service.reindex(new ReindexRequest("MATERIAL", null, null, null));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ElasticsearchSearchClient.BulkDoc>> bulk =
                ArgumentCaptor.forClass(List.class);
        verify(client).bulk(anyString(), bulk.capture(), eq(List.of()));
        assertEquals(2, bulk.getValue().size());
        assertTrue(bulk.getValue().stream().anyMatch(d -> "school:1".equals(d.id())));
        assertEquals(2, result.indexedCount());
    }

    @Test
    @DisplayName("条数校验失败删除新索引并抛 503，不切别名")
    void countMismatchRollsBackNewIndex() {
        var docs = List.of(doc("material-1-1"), doc("material-1-2"));
        when(factory.materialDocs(null, null)).thenReturn(docs);
        when(client.count(anyString())).thenReturn(1L);

        SearchUnavailableException error = assertThrows(SearchUnavailableException.class,
                () -> service.reindex(new ReindexRequest("MATERIAL", null, null, null)));

        verify(client).deleteIndex(anyString());
        verify(client, never()).switchAliases(anyString(), anyString(), anyString(), anySet(), anySet());
        assertTrue(error.getMessage().contains("条数校验失败"));
    }

    @Test
    @DisplayName("题目重建只索引 APPROVED+PUBLISHED 且有 PRIMARY 的题")
    void questionRebuildUsesPublishedQuestions() {
        var question = new com.group4.kaoyan.modules.knowledge.entity.Question();
        question.setId(7L);
        when(factory.publishedQuestions(null)).thenReturn(List.of(question));
        when(factory.questionDoc(question)).thenReturn(doc("question-7"));
        when(client.count(anyString())).thenReturn(1L);

        ReindexResult result = service.reindex(new ReindexRequest("QUESTION", null, null, null));

        ArgumentCaptor<String> mapping = ArgumentCaptor.forClass(String.class);
        verify(client).createIndex(anyString(), mapping.capture());
        assertTrue(mapping.getValue().contains("\"stem\""));
        assertTrue(mapping.getValue().contains("\"difficultyRank\""));
        assertEquals("QUESTION", result.target());
        assertEquals(1, result.indexedCount());
    }

    @Test
    @DisplayName("单文档增量同步先按 docId 删旧再 bulk 写写别名，且不误删同 docId 的院校文档")
    void syncMaterialDocIsIdempotent() {
        when(factory.materialDocs(null, 9L)).thenReturn(List.of(doc("material-9-1")));

        long count = service.syncMaterialDoc(9L);

        verify(client).deleteByTermExcluding("kaoyan_material_write", "docId", 9L,
                "docType", SearchConstants.DOC_TYPE_SCHOOL);
        verify(client, never()).deleteByTerm(anyString(), anyString(), any());
        verify(client).bulk(eq("kaoyan_material_write"), anyList(), eq(List.of()));
        verify(client).refresh("kaoyan_material_write");
        assertEquals(1, count);
    }

    @Test
    @DisplayName("下架文档按 docId 删除时同样排除院校文档")
    void deleteMaterialDocKeepsSchoolDocs() {
        service.deleteMaterialDoc(9L);

        verify(client).deleteByTermExcluding("kaoyan_material_write", "docId", 9L,
                "docType", SearchConstants.DOC_TYPE_SCHOOL);
        verify(client, never()).deleteByTerm(anyString(), anyString(), any());
        verify(client).refresh("kaoyan_material_write");
    }

    @Test
    @DisplayName("题目变为草稿/删除时增量同步等同删除")
    void syncQuestionDeletesWhenNotEligible() {
        when(factory.findQuestion(8L)).thenReturn(new com.group4.kaoyan.modules.knowledge.entity.Question());
        when(factory.questionDoc(any())).thenReturn(null);

        long count = service.syncQuestion(8L);

        verify(client).deleteByTerm("kaoyan_question_write", "questionId", 8L);
        verify(client).refresh("kaoyan_question_write");
        assertEquals(0, count);
    }

    @Test
    @DisplayName("非法 target 拒绝，避免误重建")
    void invalidTargetRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.reindex(new ReindexRequest("DOC", null, null, null)));
    }

    private SearchIndexDocumentFactory.IndexDoc doc(String id) {
        return new SearchIndexDocumentFactory.IndexDoc(id, Map.of("id", id, "title", "极限"));
    }
}
