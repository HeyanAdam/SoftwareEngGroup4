package com.group4.kaoyan.modules.admin.knowledge;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgeBaseAdminService;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeService;
import com.group4.kaoyan.modules.knowledge.service.RetrievalService;
import com.group4.kaoyan.testsupport.MybatisPlusLambdaSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("知识库管理服务")
class KnowledgeBaseAdminServiceTest {

    private KbMapper kbMapper;
    private DocumentMapper documentMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private RetrievalService retrievalService;
    private KnowledgeBaseAdminService service;

    @BeforeEach
    void setUp() {
        MybatisPlusLambdaSupport.init(KbDocument.class, KbKnowledgeBase.class, KnowledgePoint.class);
        kbMapper = mock(KbMapper.class);
        documentMapper = mock(DocumentMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        retrievalService = mock(RetrievalService.class);
        service = new KnowledgeBaseAdminService(kbMapper, documentMapper, knowledgePointMapper,
                mock(KnowledgeService.class), retrievalService);
    }

    @Test
    @DisplayName("检索测试返回知识点名称，并把命中文档的当前处理版本记为已测试")
    void retrievalTestMarksHitDocumentAndResolvesKnowledgePointName() {
        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setId(1L);
        when(kbMapper.selectById(1L)).thenReturn(kb);

        RetrievalService.Retrieved hit = new RetrievalService.Retrieved(
                "高数中值定理.md", 1001L, 12L, "定理内容", 0.87f,
                7L, 12, "微分中值定理", "DEFINITION");
        when(retrievalService.retrieve(any(RetrievalService.Query.class), any())).thenReturn(List.of(hit));

        KbDocument document = new KbDocument();
        document.setId(12L);
        document.setOriginalFilename("高数中值定理.md");
        when(documentMapper.selectList(any())).thenReturn(List.of(document));

        KnowledgePoint point = new KnowledgePoint();
        point.setId(7L);
        point.setName("拉格朗日中值定理");
        when(knowledgePointMapper.selectList(any())).thenReturn(List.of(point));

        KnowledgeBaseAdminService.RetrievalTestResp response = service.retrievalTest(1L,
                new KnowledgeBaseAdminService.RetrievalTestReq(
                        "高数中值定理怎么用", 5, "数学一", List.of()));

        assertEquals("拉格朗日中值定理", response.items().get(0).knowledgePointName());
        ArgumentCaptor<Wrapper<KbDocument>> wrapper = ArgumentCaptor.forClass(Wrapper.class);
        verify(documentMapper).update(any(), wrapper.capture());
        assertTrue(wrapper.getValue().getSqlSet().contains("retrieval_test_version"));

        ArgumentCaptor<RetrievalService.Query> query = ArgumentCaptor.forClass(RetrievalService.Query.class);
        verify(retrievalService).retrieve(query.capture(), any());
        assertTrue(query.getValue().adminScope());
        assertTrue(query.getValue().includeUnpublished());
    }
}
