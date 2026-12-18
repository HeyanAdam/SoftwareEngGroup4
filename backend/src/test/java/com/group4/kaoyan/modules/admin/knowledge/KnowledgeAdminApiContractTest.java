package com.group4.kaoyan.modules.admin.knowledge;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.GlobalExceptionHandler;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.controller.DocumentAdminController;
import com.group4.kaoyan.modules.admin.knowledge.controller.KbAdminController;
import com.group4.kaoyan.modules.admin.knowledge.controller.KnowledgePointAdminController;
import com.group4.kaoyan.modules.admin.knowledge.controller.QuestionAdminController;
import com.group4.kaoyan.modules.admin.knowledge.service.DocumentAdminService;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgeBaseAdminService;
import com.group4.kaoyan.modules.admin.knowledge.service.KnowledgePointAdminService;
import com.group4.kaoyan.modules.admin.knowledge.service.QuestionAdminService;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 管理端知识库接口契约测试。
 *
 * <p>用 standalone MockMvc 只跑 Controller + 全局异常处理器，Service 打桩，
 * 不依赖 MySQL / Redis / Milvus，校验前端真实拿到的路径、字段名和错误码。
 * 越权 403 无法在 standalone 下模拟，改为用反射锁定 {@code @SaCheckPermission} 与审计动作。</p>
 */
@DisplayName("知识库管理端接口契约")
class KnowledgeAdminApiContractTest {

    private KnowledgeBaseAdminService kbService;
    private KnowledgePointAdminService kpService;
    private DocumentAdminService docService;
    private QuestionAdminService questionService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        kbService = mock(KnowledgeBaseAdminService.class);
        kpService = mock(KnowledgePointAdminService.class);
        docService = mock(DocumentAdminService.class);
        questionService = mock(QuestionAdminService.class);
        mvc = MockMvcBuilders.standaloneSetup(
                        new KbAdminController(kbService),
                        new KnowledgePointAdminController(kpService),
                        new DocumentAdminController(docService),
                        new QuestionAdminController(questionService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new MappingJackson2HttpMessageConverter())
                .build();
    }

    private KnowledgeBaseAdminService.KbVO kbVo() {
        return new KnowledgeBaseAdminService.KbVO(1L, "考研数学一", "数学一", "公共知识库",
                1, "PUBLISHED", 3, 1, "2026-11-28T15:00:00+08:00", "2026-11-28T15:00:00+08:00");
    }

    @Test
    @DisplayName("知识库列表返回 code=0 与 list/total/page_num/page_size")
    void listKnowledgeBases() throws Exception {
        when(kbService.list(anyLong(), anyLong()))
                .thenReturn(R.PageData.of(1, List.of(kbVo()), 1, 20));

        mvc.perform(get("/api/v1/admin/knowledge-bases").param("page", "1").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("success"))
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.page_num").value(1))
                .andExpect(jsonPath("$.data.page_size").value(20))
                .andExpect(jsonPath("$.data.list[0].name").value("考研数学一"))
                .andExpect(jsonPath("$.data.list[0].publishStatus").value("PUBLISHED"));
    }

    @Test
    @DisplayName("创建知识库走 /api/v1/admin/knowledge-bases")
    void createKnowledgeBase() throws Exception {
        when(kbService.create(any())).thenReturn(kbVo());

        mvc.perform(post("/api/v1/admin/knowledge-bases")
                        .contentType("application/json")
                        .content("{\"name\":\"考研数学一\",\"subject\":\"数学一\",\"description\":\"公共知识库\",\"visibility\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.subject").value("数学一"));
    }

    @Test
    @DisplayName("资源不存在返回 HTTP 404")
    void notFoundMapping() throws Exception {
        when(kbService.get(anyLong())).thenThrow(new BizException(404, "知识库不存在：99"));

        mvc.perform(get("/api/v1/admin/knowledge-bases/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("知识库不存在：99"));
    }

    @Test
    @DisplayName("知识点树接口按 subject + tree 参数返回数组")
    void knowledgePointTree() throws Exception {
        when(kpService.list(anyString(), anyBoolean())).thenReturn(List.of(
                new KnowledgePointAdminService.KpVO(7L, "KP_MATH1_CALC_007", "数学一", null,
                        "拉格朗日中值定理", List.of("拉格朗日定理"), "", "掌握", "MEDIUM",
                        20, 1, 0, null, null, List.of())));

        mvc.perform(get("/api/v1/admin/knowledge-points")
                        .param("subject", "数学一").param("tree", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].code").value("KP_MATH1_CALC_007"))
                .andExpect(jsonPath("$.data[0].children").isArray());
    }

    @Test
    @DisplayName("检索测试返回 items，字段与契约 11.6 一致")
    void retrievalTest() throws Exception {
        when(kbService.retrievalTest(anyLong(), any())).thenReturn(
                new KnowledgeBaseAdminService.RetrievalTestResp(List.of(
                        new KnowledgeBaseAdminService.RetrievalItem(7L, "拉格朗日中值定理", 12L,
                                "高数中值定理.md", 1001L, 12, 0.87f, "片段"))));

        mvc.perform(post("/api/v1/admin/knowledge-bases/1/retrieval-test")
                        .contentType("application/json")
                        .content("{\"query\":\"高数中值定理怎么用\",\"topK\":5,\"subject\":\"数学一\","
                                + "\"knowledgePointIds\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].knowledgePointId").value(7))
                .andExpect(jsonPath("$.data.items[0].documentId").value(12))
                .andExpect(jsonPath("$.data.items[0].chunkId").value(1001))
                .andExpect(jsonPath("$.data.items[0].pageNo").value(12))
                .andExpect(jsonPath("$.data.items[0].score").value(0.87));
    }

    @Test
    @DisplayName("文档发布返回 publishStatus")
    void publishDocument() throws Exception {
        when(docService.publish(anyLong())).thenReturn(new DocumentAdminService.DocVO(
                12L, 1L, "高数中值定理.md", "md", 20480L, "数学一", "KNOWLEDGE_CARD",
                null, null, "TEAM_REVIEWED", null, List.of(), 6, "READY", "PUBLISHED",
                null, "2026-11-28T15:00:00+08:00", "2026-11-28T15:02:00+08:00"));

        mvc.perform(post("/api/v1/admin/knowledge-documents/12/publish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("READY"))
                .andExpect(jsonPath("$.data.publishStatus").value("PUBLISHED"));
    }

    @Test
    @DisplayName("发布门禁失败返回 400 + 明确原因")
    void publishRejected() throws Exception {
        when(docService.publish(anyLong()))
                .thenThrow(new BizException("文档未绑定 PRIMARY 知识点，不能发布"));

        mvc.perform(post("/api/v1/admin/knowledge-documents/12/publish"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(10000))
                .andExpect(jsonPath("$.message").value("文档未绑定 PRIMARY 知识点，不能发布"));
    }

    @Test
    @DisplayName("题库列表返回分页结构")
    void listQuestions() throws Exception {
        when(questionService.list(anyLong(), anyLong(), any(), any(), any()))
                .thenReturn(R.PageData.of(0, List.of(), 1, 20));

        mvc.perform(get("/api/v1/admin/questions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.list").isArray())
                .andExpect(jsonPath("$.data.total").value(0));
    }

    @Test
    @DisplayName("批量审核与批量发布返回逐题处理统计")
    void batchApproveAndPublishQuestions() throws Exception {
        when(questionService.batchApprove(List.of(1L, 2L))).thenReturn(
                new QuestionAdminService.BatchResult(2, 1, 1, List.of()));
        when(questionService.batchPublish(List.of(1L, 2L))).thenReturn(
                new QuestionAdminService.BatchResult(2, 1, 0, List.of("题目 2：未审核")));

        mvc.perform(post("/api/v1/admin/questions/batch-approve")
                        .contentType("application/json")
                        .content("{\"ids\":[1,2]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requested").value(2))
                .andExpect(jsonPath("$.data.processed").value(1))
                .andExpect(jsonPath("$.data.skipped").value(1));

        mvc.perform(post("/api/v1/admin/questions/batch-publish")
                        .contentType("application/json")
                        .content("{\"ids\":[1,2]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.processed").value(1))
                .andExpect(jsonPath("$.data.errors[0]").value("题目 2：未审核"));
    }

    @Test
    @DisplayName("权限注解与契约 10 的权限表一致")
    void permissionAnnotations() throws Exception {
        assertEquals("kb:view", permission(KbAdminController.class, "list", long.class, long.class));
        assertEquals("kb:create", permission(KbAdminController.class, "create",
                KnowledgeBaseAdminService.CreateReq.class));
        assertEquals("kb:delete", permission(KbAdminController.class, "delete", Long.class));
        assertEquals("admin:vector:manage", permission(KbAdminController.class, "rebuildVectors", Long.class));
        assertEquals("kb:view", permission(KbAdminController.class, "retrievalTest",
                Long.class, KnowledgeBaseAdminService.RetrievalTestReq.class));

        assertEquals("kb:view", permission(DocumentAdminController.class, "list",
                Long.class, long.class, long.class));
        assertEquals("doc:upload", permission(DocumentAdminController.class, "publish", Long.class));
        assertEquals("doc:delete", permission(DocumentAdminController.class, "delete", Long.class));
        assertEquals("doc:upload", permission(QuestionAdminController.class, "create",
                QuestionAdminService.SaveReq.class));
        assertEquals("doc:upload", permission(QuestionAdminController.class, "batchApprove",
                QuestionAdminController.BatchIdsRequest.class));
        assertEquals("doc:upload", permission(QuestionAdminController.class, "batchPublish",
                QuestionAdminController.BatchIdsRequest.class));
        assertEquals("doc:delete", permission(QuestionAdminController.class, "delete", Long.class));
        assertEquals("kb:create", permission(KnowledgePointAdminController.class, "create",
                KnowledgePointAdminService.CreateReq.class));
    }

    @Test
    @DisplayName("清点全部写操作的审计动作，覆盖契约列出的 11 个")
    void auditActions() {
        Set<String> actions = new HashSet<>();
        for (Class<?> clazz : List.of(KbAdminController.class, KnowledgePointAdminController.class,
                DocumentAdminController.class, QuestionAdminController.class)) {
            for (Method m : clazz.getDeclaredMethods()) {
                AuditLog audit = m.getAnnotation(AuditLog.class);
                if (audit != null) {
                    actions.add(audit.action());
                }
            }
        }
        Set<String> required = Set.of("CREATE_KB", "UPDATE_KB", "DELETE_KB",
                "IMPORT_KNOWLEDGE_POINTS", "UPLOAD_DOCUMENT", "UPDATE_DOCUMENT_METADATA",
                "PUBLISH_DOCUMENT", "UNPUBLISH_DOCUMENT", "REPARSE_DOCUMENT",
                "REBUILD_VECTORS", "DELETE_DOCUMENT");
        assertTrue(actions.containsAll(required), "缺少审计动作：" + required.stream()
                .filter(a -> !actions.contains(a)).toList());
    }

    private String permission(Class<?> clazz, String method, Class<?>... params) throws Exception {
        Method m = clazz.getDeclaredMethod(method, params);
        SaCheckPermission annotation = m.getAnnotation(SaCheckPermission.class);
        assertTrue(annotation != null, clazz.getSimpleName() + "." + method + " 缺少 @SaCheckPermission");
        return annotation.value()[0];
    }
}
