package com.group4.kaoyan.modules.knowledge.service;

import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.search.sync.SearchIndexSyncProducer;
import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import com.group4.kaoyan.platform.cleanup.ResourceCleanupService;
import com.group4.kaoyan.platform.messaging.service.AsyncTaskService;
import com.group4.kaoyan.platform.storage.StorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockMultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("知识库上传校验")
class KnowledgeServiceUploadValidationTest {

    private KbMapper kbMapper;
    private KnowledgePointMapper knowledgePointMapper;
    private StorageService storageService;
    private KnowledgeService service;

    @BeforeEach
    void setUp() {
        kbMapper = mock(KbMapper.class);
        knowledgePointMapper = mock(KnowledgePointMapper.class);
        storageService = mock(StorageService.class);
        service = new KnowledgeService(
                kbMapper,
                mock(DocumentMapper.class),
                mock(ChunkMapper.class),
                mock(DocumentKnowledgePointMapper.class),
                knowledgePointMapper,
                storageService,
                mock(SearchIndexSyncProducer.class),
                mock(DocumentProcessService.class),
                mock(AsyncTaskService.class),
                mock(ResourceCleanupService.class));
    }

    @Test
    @DisplayName("非法科目在写入 MinIO 前拒绝，业务码为 10000")
    void invalidSubjectRejectedBeforeStorage() {
        KbKnowledgeBase kb = kb();
        when(kbMapper.selectById(1L)).thenReturn(kb);
        MockMultipartFile file = new MockMultipartFile(
                "file", "中值定理.md", "text/markdown", "内容".getBytes());

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.hasPermission(PermissionConstants.DOC_UPLOAD)).thenReturn(true);
            BizException error = assertThrows(BizException.class, () -> service.upload(1L, file,
                    new KnowledgeService.UploadMeta(
                            "英语", "KNOWLEDGE_CARD", List.of(7L), null, null, null, null)));
            assertEquals(ErrorCode.PARAM_INVALID, error.getCode());
        }
        verify(storageService, never()).upload(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyLong(),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("不存在或异科目的知识点在上传前拒绝")
    void invalidKnowledgePointRejected() {
        when(kbMapper.selectById(1L)).thenReturn(kb());
        KnowledgePoint english = new KnowledgePoint();
        english.setId(7L);
        english.setSubject("英语");
        when(knowledgePointMapper.selectById(7L)).thenReturn(english);
        MockMultipartFile file = new MockMultipartFile(
                "file", "中值定理.md", "text/markdown", "内容".getBytes());

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.hasPermission(PermissionConstants.DOC_UPLOAD)).thenReturn(true);
            BizException error = assertThrows(BizException.class, () -> service.upload(1L, file,
                    new KnowledgeService.UploadMeta(
                            "数学一", "KNOWLEDGE_CARD", List.of(7L), null, null, null, null)));
            assertEquals(ErrorCode.PARAM_INVALID, error.getCode());
        }
    }

    private KbKnowledgeBase kb() {
        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setId(1L);
        kb.setSubject("数学一");
        kb.setUserId(100L);
        return kb;
    }
}
