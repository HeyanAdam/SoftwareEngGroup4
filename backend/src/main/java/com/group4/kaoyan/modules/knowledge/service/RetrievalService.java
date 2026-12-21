package com.group4.kaoyan.modules.knowledge.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.config.AiProperties;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentChunk;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.platform.ai.embedding.EmbeddingClient;
import com.group4.kaoyan.platform.ai.vectorstore.VectorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 检索：问题向量化 → Milvus TopK → 元数据过滤 → 阈值过滤。
 *
 * <p>数一知识库口径（契约 12 / B 文档第 7 步）：</p>
 * <ul>
 *   <li>只检索 {@code PUBLISHED} 文档的切片，{@code READY} 不等于可检索；</li>
 *   <li>支持按科目 {@code subject} 和知识点 {@code knowledge_point_id} 过滤，
 *       过滤条件拼在 Milvus 表达式里，先过滤再算余弦；</li>
 *   <li>元数据缺失时直接返回空，绝不回退成无条件全库检索；</li>
 *   <li>数据权限沿用原口径：管理员按 kbId，普通用户只认公开库。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private final EmbeddingClient embeddingClient;
    private final VectorStore vectorStore;
    private final KbMapper kbMapper;
    private final DocumentMapper documentMapper;
    private final ChunkMapper chunkMapper;
    private final AiProperties props;
    private final SubjectRecognitionService subjectRecognitionService;

    /**
     * 命中片段。前 5 个字段保持原有顺序，聊天模块仍按 {@code docName/docId/chunkId/score/content}
     * 取值，不需要改动；后面新增知识点与页码，供管理端检索测试使用。
     */
    public record Retrieved(String docName, long chunkId, long docId, String content, float score,
                            long knowledgePointId, int pageNo, String chapter, String contentType) {

        /** 兼容旧调用方：只给基础字段，知识点与页码缺省 */
        public Retrieved(String docName, long chunkId, long docId, String content, float score) {
            this(docName, chunkId, docId, content, score, 0L, -1, null, null);
        }
    }

    /**
     * 检索过滤条件。{@code kbId}/{@code subject}/{@code knowledgePointIds} 为空表示不限。
     *
     * <p>{@code includeUnpublished} 只给管理端“检索测试”用：发布前也要能验证命中效果，
     * 因此此时只要求文档 {@code READY}，不要求 {@code PUBLISHED}；学生答疑链路必须保持 false。</p>
     */
    public record Query(Long kbId, String subject, List<Long> knowledgePointIds,
                        boolean adminScope, int topK, Double scoreThreshold, boolean includeUnpublished) {

        /** 兼容既有调用方：默认只检索已发布文档 */
        public Query(Long kbId, String subject, List<Long> knowledgePointIds,
                     boolean adminScope, int topK, Double scoreThreshold) {
            this(kbId, subject, knowledgePointIds, adminScope, topK, scoreThreshold, false);
        }

        public static Query of(Long kbId, String subject, List<Long> kpIds, boolean adminScope) {
            return new Query(kbId, subject, kpIds, adminScope, 0, null, false);
        }
    }

    /**
     * 旧签名：从当前 HTTP 登录态判断管理员视角，仅供尚未迁移的 HTTP 调用方使用。
     *
     * <p>「管理员视角」按权限码 {@code doc:upload}（文档维护能力）判定，不再看角色名，
     * 这样后台给普通角色授予文档维护权限后，该角色也能在管理端做检索测试。</p>
     *
     * <p>流式核心（含 MQ 消费者）必须使用 {@link #retrieve(Long, String, boolean)}，
     * 否则后台线程没有 {@code StpUtil} 上下文会直接失败。</p>
     */
    public List<Retrieved> retrieve(Long kbId, String query) {
        return retrieve(kbId, query, StpUtil.hasPermission(PermissionConstants.DOC_UPLOAD));
    }

    /**
     * 显式传入“是否管理员视角”的检索入口：不读取任何线程上下文，HTTP / 后台任务通用。
     *
     * <p>学生答疑链路走的正是这个入口（B 文档第 7 步：问题 → 科目识别 → Embedding
     * → Milvus 检索已发布切片）。科目在这里由 {@link SubjectRecognitionService} 识别，
     * 识别不到时 {@code subject} 为 {@code null}，检索只按知识库/文档范围收窄，
     * 不会放宽成无条件全库检索。管理端检索测试要显式指定科目时，
     * 请改用 {@link #retrieve(Query, String)}，不要走本方法，避免被识别结果覆盖。</p>
     */
    public List<Retrieved> retrieve(Long kbId, String query, boolean adminScope) {
        String subject = null;
        try {
            subject = subjectRecognitionService.recognize(query);
        } catch (Exception e) {
            // 科目识别是增强能力，识别失败不能阻断答疑
            log.warn("科目识别异常，本次不限定科目：{}", e.getMessage());
        }
        return retrieve(new Query(kbId, subject, null, adminScope, 0, null), query);
    }

    /** 统一检索入口：先按元数据过滤，再按余弦相似度取 TopK，最后过阈值。 */
    public List<Retrieved> retrieve(Query q, String query) {
        if (query == null || query.isBlank()) {
            throw new BizException("检索问题不能为空");
        }
        String expr = buildExpr(q);
        if (expr == null) {
            return List.of();
        }
        int topK = q.topK() > 0 ? q.topK() : props.getMilvus().getTopK();
        double threshold = q.scoreThreshold() != null
                ? q.scoreThreshold() : props.getMilvus().getScoreThreshold();
        float[] vector = embeddingClient.embedOne(query);
        List<VectorStore.Hit> hits = vectorStore.search(vector, expr, topK);
        log.debug("检索 expr={}，命中 {} 条", expr, hits.size());
        return hits.stream()
                .filter(h -> h.score() >= threshold)
                .map(h -> new Retrieved(h.sourceFilename(), h.chunkId(), h.docId(), h.content(),
                        h.score(), h.knowledgePointId(), h.pageNo(), h.chapter(), h.contentType()))
                .toList();
    }

    /**
     * 拼 Milvus 过滤表达式。
     *
     * <p>返回 {@code null} 表示“没有任何可检索数据”，调用方直接返回空列表；
     * 这里刻意不做“过滤条件为空就放宽成全库”的兜底。</p>
     */
    String buildExpr(Query q) {
        List<Long> kbIds = resolveKbIds(q);
        if (kbIds.isEmpty()) {
            return null;
        }
        List<KbDocument> docs = retrievableDocs(kbIds, q.subject(), q.includeUnpublished());
        if (docs.isEmpty()) {
            log.info("知识库 {} 下没有可检索文档，本次不检索", kbIds);
            return null;
        }
        List<Long> docIds = docs.stream().map(KbDocument::getId).toList();
        List<Long> chunkIds = retrievableChunkIds(docs, q.includeUnpublished());
        if (chunkIds.isEmpty()) {
            log.info("知识库 {} 下没有可检索切片，本次不检索", kbIds);
            return null;
        }
        StringBuilder expr = new StringBuilder();
        if (q.subject() != null && !q.subject().isBlank()) {
            expr.append("subject == \"").append(q.subject().trim().replace("\"", "")).append('"');
        }
        append(expr, "kb_id in " + list(kbIds));
        append(expr, "doc_id in " + list(docIds));
        append(expr, "chunk_id in " + list(chunkIds));
        if (q.knowledgePointIds() != null && !q.knowledgePointIds().isEmpty()) {
            List<Long> kpIds = q.knowledgePointIds().stream()
                    .filter(id -> id != null && id > 0).distinct().toList();
            if (kpIds.isEmpty()) {
                return null;
            }
            append(expr, "knowledge_point_id in " + list(kpIds));
        }
        return expr.toString();
    }

    private List<Long> resolveKbIds(Query q) {
        if (q.adminScope()) {
            if (q.kbId() == null) {
                return kbMapper.selectList(Wrappers.<KbKnowledgeBase>lambdaQuery()
                                .eq(KbKnowledgeBase::getStatus, 1))
                        .stream().map(KbKnowledgeBase::getId).toList();
            }
            if (kbMapper.selectById(q.kbId()) == null) {
                throw new BizException(404, "知识库不存在");
            }
            return List.of(q.kbId());
        }
        // 普通用户：不认 kbId（无权知道库结构，前端传了也忽略），统一检索公开库
        return kbMapper.selectList(Wrappers.<KbKnowledgeBase>lambdaQuery()
                        .eq(KbKnowledgeBase::getVisibility, KnowledgeService.VISIBILITY_PUBLIC)
                        .eq(KbKnowledgeBase::getStatus, 1)
                        .eq(KbKnowledgeBase::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED))
                .stream().map(KbKnowledgeBase::getId).toList();
    }

    /**
     * 学生只认 PUBLISHED；管理端可检索 READY 草稿和仍保留旧已发布版本的文档。
     */
    private List<KbDocument> retrievableDocs(List<Long> kbIds, String subject, boolean includeUnpublished) {
        return documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                        .select(KbDocument::getId,
                                KbDocument::getActiveContentVersion,
                                KbDocument::getProcessingContentVersion)
                        .in(KbDocument::getKbId, kbIds)
                        .eq(!includeUnpublished,
                                KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                        .and(includeUnpublished, wrapper -> wrapper
                                .eq(KbDocument::getStatus, KnowledgeConstants.DOC_READY)
                                .or()
                                .eq(KbDocument::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED))
                        .eq(subject != null && !subject.isBlank(), KbDocument::getSubject, subject))
                .stream().toList();
    }

    /**
     * Milvus 用切片 ID 精确限定版本。学生使用 activeContentVersion，管理端测试最新处理版本。
     */
    private List<Long> retrievableChunkIds(List<KbDocument> docs, boolean includeUnpublished) {
        if (docs.isEmpty()) {
            return List.of();
        }
        List<Long> docIds = docs.stream().map(KbDocument::getId).toList();
        Map<Long, Integer> expectedVersions = docs.stream().collect(Collectors.toMap(
                KbDocument::getId,
                doc -> includeUnpublished
                        ? versionOf(doc.getProcessingContentVersion())
                        : versionOf(doc.getActiveContentVersion()),
                (left, right) -> left));
        return chunkMapper.selectList(Wrappers.<KbDocumentChunk>lambdaQuery()
                        .select(KbDocumentChunk::getId, KbDocumentChunk::getDocId,
                                KbDocumentChunk::getContentVersion)
                        .in(KbDocumentChunk::getDocId, docIds))
                .stream()
                .filter(chunk -> expectedVersions.getOrDefault(chunk.getDocId(), -1)
                        .equals(chunk.getContentVersion()))
                .map(KbDocumentChunk::getId)
                .toList();
    }

    private static int versionOf(Integer version) {
        return version == null ? 0 : version;
    }

    private static void append(StringBuilder expr, String clause) {
        if (expr.length() > 0) {
            expr.append(" && ");
        }
        expr.append(clause);
    }

    private static String list(List<Long> ids) {
        return "[" + ids.stream().map(String::valueOf).collect(Collectors.joining(", ")) + "]";
    }

    /** 把命中片段拼成带编号的上下文，供 Prompt 使用 */
    public String buildContext(List<Retrieved> items) {
        if (items == null || items.isEmpty()) {
            return "（未检索到相关片段）";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            Retrieved r = items.get(i);
            sb.append('[').append(i + 1).append("] 来源《").append(r.docName()).append('》');
            if (r.pageNo() > 0) {
                sb.append(" 第").append(r.pageNo()).append("页");
            }
            if (r.chapter() != null && !r.chapter().isBlank()) {
                sb.append(" · ").append(r.chapter());
            }
            sb.append('\n').append(r.content()).append("\n\n");
        }
        return sb.toString();
    }
}
