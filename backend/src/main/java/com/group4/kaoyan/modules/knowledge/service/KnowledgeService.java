package com.group4.kaoyan.modules.knowledge.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.ErrorCode;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.ChunkMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.search.sync.SearchIndexSyncProducer;
import com.group4.kaoyan.platform.cleanup.ResourceCleanupService;
import com.group4.kaoyan.platform.messaging.service.AsyncTaskService;
import com.group4.kaoyan.platform.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 知识库与文档。
 *
 * 权限模型（2026-12 起改为「权限码驱动」，不再看角色名）：
 * - 读（列表、详情、文档列表、原文）：kb:view；
 * - 写：建库/改库 kb:create、删库 kb:delete、上传与重解析 doc:upload、
 *   删文档 doc:delete、重建向量 admin:vector:manage。
 * 接口层 @SaCheckPermission + 此处二次校验，两道判定用同一套权限码，
 * 所以后台给任何角色勾上对应权限，该角色用户立刻就能用，不需要改代码。
 */
// [精读] 所属任务：全文检索（外部接入点：知识库/文档删除）。
// [精读] 文件定位：删除知识库或文档时，在业务删除的同时调用 SearchIndexSyncProducer.materialDelete 写 sys_message_outbox，异步把该 docId 的切片从 material 索引移出（与向量、对象清理并列，失败可由重建兜底）。
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeService {

    public static final int VISIBILITY_PUBLIC = 1;
    public static final int VISIBILITY_PRIVATE = 0;

    private final KbMapper kbMapper;
    private final DocumentMapper documentMapper;
    private final ChunkMapper chunkMapper;
    private final DocumentKnowledgePointMapper docKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final StorageService storageService;
    private final SearchIndexSyncProducer searchIndexSyncProducer;
    private final DocumentProcessService documentProcessService;
    private final AsyncTaskService asyncTaskService;
    private final ResourceCleanupService cleanupService;

    /** 文档解析是否走 Outbox + MQ；关闭时回退为本地异步线程（离线开发兜底）。 */
    @Value("${kaoyan.mq.doc-parse-enabled:true}")
    private boolean docParseEnabled;

    /** 上传元数据（对应契约 11.3 上传表单的非文件字段） */
    public record UploadMeta(String subject, String docType, List<Long> knowledgePointIds,
                             String sourceName, String sourceUrl, String authority, Integer examYear) {
    }

    // ============ 知识库 ============

    /** 建库（旧签名）：保留给原有 /api/v1/knowledge-bases 调用方 */
    @Transactional(rollbackFor = Exception.class)
    public KbKnowledgeBase create(String name, String description) {
        return create(name, null, description, VISIBILITY_PUBLIC);
    }

    /** 建库：管理员操作，默认公开，普通用户才能检索到 */
    @Transactional(rollbackFor = Exception.class)
    public KbKnowledgeBase create(String name, String subject, String description, Integer visibility) {
        requireContentWrite(PermissionConstants.KB_CREATE, "缺少 kb:create 权限，无法创建知识库");
        if (name == null || name.isBlank()) {
            throw new BizException("知识库名称不能为空");
        }
        KbKnowledgeBase kb = new KbKnowledgeBase();
        kb.setName(name.trim());
        kb.setSubject(blankToNull(subject));
        kb.setDescription(description);
        kb.setUserId(currentUserId());
        kb.setVisibility(visibility == null ? VISIBILITY_PUBLIC : visibility);
        kb.setPublishStatus(KnowledgeConstants.PUBLISH_PUBLISHED);
        kb.setDocCount(0);
        kb.setStatus(1);
        kb.setCreateTime(LocalDateTime.now());
        kb.setUpdateTime(LocalDateTime.now());
        kbMapper.insert(kb);
        return kb;
    }

    /** 更新知识库基本信息：传 null 表示不改 */
    @Transactional(rollbackFor = Exception.class)
    public KbKnowledgeBase update(Long id, String name, String subject, String description,
                                  Integer visibility, String publishStatus) {
        requireContentWrite(PermissionConstants.KB_CREATE, "缺少 kb:create 权限，无法修改知识库");
        KbKnowledgeBase kb = requireKb(id);
        if (name != null && name.isBlank()) {
            throw new BizException("知识库名称不能为空");
        }
        if (publishStatus != null && !KnowledgeConstants.isValidPublishStatus(publishStatus)) {
            throw new BizException("发布状态非法：" + publishStatus);
        }
        KbKnowledgeBase upd = new KbKnowledgeBase();
        upd.setId(id);
        upd.setName(name == null ? null : name.trim());
        upd.setSubject(subject);
        upd.setDescription(description);
        upd.setVisibility(visibility);
        upd.setPublishStatus(publishStatus);
        upd.setUpdateTime(LocalDateTime.now());
        kbMapper.updateById(upd);
        return requireKb(kb.getId());
    }

    /** 列表：后台管理能力，仅管理员；普通用户只能通过问答使用数据，看不到库结构 */
    public List<KbKnowledgeBase> listKnowledgeBases() {
        requireContentRead("当前角色不可浏览知识库");
        return kbMapper.selectList(Wrappers.<KbKnowledgeBase>lambdaQuery()
                .orderByDesc(KbKnowledgeBase::getId));
    }

    public KbKnowledgeBase getKnowledgeBase(Long id) {
        requireContentRead("当前角色不可访问知识库");
        return requireKb(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteKnowledgeBase(Long id) {
        requireContentWrite(PermissionConstants.KB_DELETE, "缺少 kb:delete 权限，无法删除知识库");
        KbKnowledgeBase kb = requireKb(id);
        List<KbDocument> docs = documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .eq(KbDocument::getKbId, kb.getId()));
        for (KbDocument doc : docs) {
            cleanupService.enqueueVectorByDoc(doc.getId());
            cleanupService.enqueueObject(doc.getObjectKey());
            docKpMapper.deleteByDocumentId(doc.getId());
            chunkMapper.deleteByDocId(doc.getId());
            searchIndexSyncProducer.materialDelete(doc.getId());
        }
        documentMapper.delete(Wrappers.<KbDocument>lambdaQuery().eq(KbDocument::getKbId, kb.getId()));
        cleanupService.enqueueVectorByKb(kb.getId());
        kbMapper.deleteById(kb.getId());
    }

    // ============ 文档 ============

    /** 上传（旧签名）：不带元数据，行为与改造前一致 */
    public KbDocument upload(Long kbId, MultipartFile file) {
        return upload(kbId, file, null);
    }

    public KbDocument upload(Long kbId, MultipartFile file, UploadMeta meta) {
        requireContentWrite(PermissionConstants.DOC_UPLOAD, "缺少 doc:upload 权限，无法上传文档");
        KbKnowledgeBase kb = requireKb(kbId);
        if (file == null || file.isEmpty()) {
            throw new BizException("上传文件为空");
        }
        String subject = validateUploadSubject(kb, meta);
        List<Long> knowledgePointIds = validateUploadKnowledgePoints(meta, subject);
        String original = file.getOriginalFilename() == null ? "unknown" : file.getOriginalFilename();
        String ext = StringUtils.getFilenameExtension(original);
        String objectKey = kb.getUserId() + "/" + kbId + "/" + UUID.randomUUID()
                + (ext == null ? "" : "." + ext);
        try (InputStream in = file.getInputStream()) {
            storageService.upload(objectKey, in, file.getSize(), file.getContentType());
        } catch (IOException e) {
            throw new BizException(ErrorCode.SERVER_ERROR, "读取上传文件失败：" + e.getMessage());
        }

        KbDocument doc = new KbDocument();
        doc.setKbId(kbId);
        doc.setUserId(currentUserId());
        doc.setOriginalFilename(original);
        doc.setFileExt(ext);
        doc.setFileSize(file.getSize());
        doc.setObjectKey(objectKey);
        doc.setChunkCount(0);
        doc.setStatus(KnowledgeConstants.DOC_UPLOADED);
        doc.setPublishStatus(KnowledgeConstants.PUBLISH_DRAFT);
        doc.setActiveContentVersion(0);
        doc.setProcessingContentVersion(1);
        doc.setCreateTime(LocalDateTime.now());
        doc.setUpdateTime(LocalDateTime.now());
        if (meta != null) {
            doc.setSubject(subject);
            doc.setDocType(validateDocType(meta.docType()));
            doc.setSourceName(meta.sourceName());
            doc.setSourceUrl(meta.sourceUrl());
            doc.setAuthority(validateAuthority(meta.authority()));
            doc.setExamYear(meta.examYear());
        } else {
            doc.setSubject(subject);
        }
        documentMapper.insert(doc);

        for (Long kpId : knowledgePointIds) {
            KbDocumentKnowledgePoint rel = new KbDocumentKnowledgePoint();
            rel.setDocumentId(doc.getId());
            rel.setKnowledgePointId(kpId);
            rel.setRelationType(KnowledgeConstants.RELATION_PRIMARY);
            rel.setWeight(BigDecimal.ONE);
            docKpMapper.insert(rel);
        }

        kbMapper.updateById(incDocCount(kbId, 1));
        submitDocParse(doc);
        return doc;
    }

    public List<KbDocument> listDocuments(Long kbId) {
        requireContentRead("当前角色不可浏览文档列表");
        requireKb(kbId);
        return documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .select(KbDocument::getId, KbDocument::getKbId, KbDocument::getOriginalFilename,
                        KbDocument::getFileExt, KbDocument::getFileSize, KbDocument::getChunkCount,
                        KbDocument::getStatus, KbDocument::getErrorMsg, KbDocument::getCreateTime,
                        KbDocument::getUpdateTime, KbDocument::getSubject, KbDocument::getDocType,
                        KbDocument::getSourceName, KbDocument::getSourceUrl, KbDocument::getAuthority,
                        KbDocument::getExamYear, KbDocument::getPublishStatus,
                        KbDocument::getActiveContentVersion, KbDocument::getProcessingContentVersion,
                        KbDocument::getRetrievalTestVersion, KbDocument::getRetrievalTestTime)
                .eq(KbDocument::getKbId, kbId)
                .orderByDesc(KbDocument::getId));
    }

    /** 详情含原文全文：仅管理员可见（普通用户拿不到库里的原文） */
    public KbDocument getDocument(Long docId) {
        requireContentRead("当前角色不可查看文档原文");
        KbDocument doc = documentMapper.selectById(docId);
        if (doc == null) {
            throw new BizException(404, "文档不存在");
        }
        return doc;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDocument(Long docId) {
        requireContentWrite(PermissionConstants.DOC_DELETE, "缺少 doc:delete 权限，无法删除文档");
        KbDocument doc = getDocument(docId);
        cleanupService.enqueueVectorByDoc(docId);
        cleanupService.enqueueObject(doc.getObjectKey());
        docKpMapper.deleteByDocumentId(docId);
        chunkMapper.deleteByDocId(docId);
        documentMapper.deleteById(docId);
        kbMapper.updateById(incDocCount(doc.getKbId(), -1));
        searchIndexSyncProducer.materialDelete(docId);
    }

    /**
     * 重新解析单个文档。
     *
     * <p>不在提交前删除旧切片和旧向量：流水线会先写新切片、新向量，成功后再精确删除旧数据，
     * 已发布文档在重试期间旧版本仍然可检索（契约 14）。</p>
     */
    public void reparse(Long docId) {
        requireContentWrite(PermissionConstants.ADMIN_VECTOR_MANAGE, "缺少 admin:vector:manage 权限，无法重建文档向量");
        KbDocument doc = getDocument(docId);
        markPending(docId);
        submitDocParse(doc);
        log.info("文档已提交重建：docId={}, kbId={}", docId, doc.getKbId());
    }

    /**
     * 重建整个知识库的向量（管理员修复用）：逐文档重新入队。
     * 不加 @Transactional：任务要先于异步线程可见，否则异步线程可能读到未提交状态。
     */
    public int reindexKnowledgeBase(Long kbId) {
        requireContentWrite(PermissionConstants.ADMIN_VECTOR_MANAGE, "缺少 admin:vector:manage 权限，无法重建知识库向量");
        requireKb(kbId);
        List<KbDocument> docs = documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                .eq(KbDocument::getKbId, kbId));
        for (KbDocument doc : docs) {
            markPending(doc.getId());
            submitDocParse(doc);
        }
        log.info("知识库重建已提交：kbId={}，文档数={}", kbId, docs.size());
        return docs.size();
    }

    // ============ 内部 ============

    /** 文档解析入口：默认落任务 + Outbox 走 MQ；开关关闭时回退本地异步线程。 */
    private void submitDocParse(KbDocument doc) {
        if (!docParseEnabled) {
            documentProcessService.process(doc.getId());
            return;
        }
        asyncTaskService.createDocParseTask(doc.getUserId(), doc.getId(),
                doc.getOriginalFilename(), doc.getObjectKey());
    }

    /** 只标记“待重新处理”，旧切片与旧向量保留到新版本写成功 */
    private void markPending(Long docId) {
        KbDocument current = requireKbDocument(docId);
        int expectedVersion = current.getProcessingContentVersion() == null
                ? 1 : current.getProcessingContentVersion();
        int affected = documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                .eq(KbDocument::getId, docId)
                .eq(KbDocument::getProcessingContentVersion, expectedVersion)
                .set(KbDocument::getStatus, KnowledgeConstants.DOC_UPLOADED)
                .set(KbDocument::getErrorMsg, null)
                .set(KbDocument::getRetrievalTestVersion, null)
                .set(KbDocument::getRetrievalTestTime, null)
                .setSql("processing_content_version = processing_content_version + 1")
                .set(KbDocument::getUpdateTime, LocalDateTime.now()));
        if (affected == 0) {
            throw new BizException(409, "文档正在被其他任务更新，请刷新后重试");
        }
    }

    private String validateUploadSubject(KbKnowledgeBase kb, UploadMeta meta) {
        String subject = meta == null ? null : blankToNull(meta.subject());
        if (subject == null) {
            subject = blankToNull(kb.getSubject());
        }
        if (subject == null) {
            subject = KnowledgeConstants.SUBJECT_MATH1;
        }
        if (!KnowledgeConstants.SUBJECTS.contains(subject)) {
            throw new BizException("不支持的科目：" + subject);
        }
        return subject;
    }

    private List<Long> validateUploadKnowledgePoints(UploadMeta meta, String subject) {
        if (meta == null || meta.knowledgePointIds() == null) {
            return List.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (Long id : meta.knowledgePointIds()) {
            if (id == null || id <= 0) {
                throw new BizException("知识点 ID 非法：" + id);
            }
            ids.add(id);
        }
        for (Long id : ids) {
            KnowledgePoint point = knowledgePointMapper.selectById(id);
            if (point == null) {
                throw new BizException(404, "知识点不存在：" + id);
            }
            if (!subject.equals(point.getSubject())) {
                throw new BizException("知识点科目与文档不一致：" + id);
            }
        }
        return List.copyOf(ids);
    }

    private KbDocument requireKbDocument(Long docId) {
        KbDocument document = documentMapper.selectById(docId);
        if (document == null) {
            throw new BizException(404, "文档不存在：" + docId);
        }
        return document;
    }

    private String validateDocType(String docType) {
        if (docType == null || docType.isBlank()) {
            return null;
        }
        String v = docType.trim().toUpperCase();
        if (!KnowledgeConstants.DOC_TYPES.contains(v)) {
            throw new BizException("文档类型非法：" + docType);
        }
        return v;
    }

    private String validateAuthority(String authority) {
        if (authority == null || authority.isBlank()) {
            return null;
        }
        String v = authority.trim().toUpperCase();
        if (!KnowledgeConstants.AUTHORITIES.contains(v)) {
            throw new BizException("权威级别非法：" + authority);
        }
        return v;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** 知识库读取：仅管理员；普通用户没有任何浏览入口 */
    private KbKnowledgeBase requireKb(Long kbId) {
        KbKnowledgeBase kb = kbMapper.selectById(kbId);
        if (kb == null) {
            throw new BizException(404, "知识库不存在");
        }
        return kb;
    }

    private void requireContentRead(String message) {
        if (!StpUtil.hasPermission(PermissionConstants.KB_VIEW)) {
            throw new BizException(ErrorCode.NO_PERMISSION, message);
        }
    }

    /** 写操作按权限码判定：调用方传入本次写操作真正需要的权限码。 */
    private void requireContentWrite(String permissionCode, String message) {
        if (!StpUtil.hasPermission(permissionCode)) {
            throw new BizException(ErrorCode.NO_PERMISSION, message);
        }
    }

    private KbKnowledgeBase incDocCount(Long kbId, int delta) {
        KbKnowledgeBase kb = kbMapper.selectById(kbId);
        int count = kb == null || kb.getDocCount() == null ? 0 : kb.getDocCount();
        KbKnowledgeBase upd = new KbKnowledgeBase();
        upd.setId(kbId);
        upd.setDocCount(Math.max(0, count + delta));
        upd.setUpdateTime(LocalDateTime.now());
        return upd;
    }

    private Long currentUserId() {
        return StpUtil.getLoginIdAsLong();
    }
}