package com.group4.kaoyan.modules.admin.knowledge.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.dto.VoSupport;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KbKnowledgeBase;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KbMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeService;
import com.group4.kaoyan.modules.knowledge.service.RetrievalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库管理端服务（契约 11.1、11.6）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeBaseAdminService {

    private final KbMapper kbMapper;
    private final DocumentMapper documentMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgeService knowledgeService;
    private final RetrievalService retrievalService;

    public record KbVO(Long id, String name, String subject, String description, Integer visibility,
                       String publishStatus, Integer docCount, Integer status,
                       String createTime, String updateTime) {
    }

    public record CreateReq(
            @NotBlank(message = "知识库名称不能为空")
            @Size(max = 100, message = "知识库名称不能超过 100 位")
            String name,
            @NotBlank(message = "知识库科目不能为空")
            @Size(max = 32, message = "知识库科目不能超过 32 位")
            String subject,
            @Size(max = 1000, message = "知识库描述不能超过 1000 字")
            String description,
            @Min(value = 0, message = "可见性只能是 0 或 1")
            @Max(value = 1, message = "可见性只能是 0 或 1")
            Integer visibility) {
    }

    public record UpdateReq(
            @Size(max = 100, message = "知识库名称不能超过 100 位")
            String name,
            @Size(max = 32, message = "知识库科目不能超过 32 位")
            String subject,
            @Size(max = 1000, message = "知识库描述不能超过 1000 字")
            String description,
            @Min(value = 0, message = "可见性只能是 0 或 1")
            @Max(value = 1, message = "可见性只能是 0 或 1")
            Integer visibility,
            @Size(max = 32, message = "发布状态不能超过 32 位")
            String publishStatus) {
    }

    public record RetrievalTestReq(
            @NotBlank(message = "检索问题不能为空")
            @Size(max = 10000, message = "检索问题不能超过 10000 字")
            String query,
            @Min(value = 1, message = "topK 至少为 1")
            @Max(value = 50, message = "topK 不能超过 50")
            Integer topK,
            @Size(max = 32, message = "科目不能超过 32 位")
            String subject,
            @Size(max = 100, message = "知识点筛选不能超过 100 个")
            List<@Positive Long> knowledgePointIds) {
    }

    public record RetrievalItem(Long knowledgePointId, String knowledgePointName, Long documentId,
                                String documentName, Long chunkId, Integer pageNo, Float score,
                                String snippet) {
    }

    public record RetrievalTestResp(List<RetrievalItem> items) {
    }

    public record RebuildResp(int documentCount) {
    }

    // ---------- 知识库 ----------

    public R.PageData<KbVO> list(long pageNum, long pageSize) {
        IPage<KbKnowledgeBase> p = kbMapper.selectPage(
                new Page<>(Math.max(1, pageNum), Math.max(1, Math.min(200, pageSize))),
                Wrappers.<KbKnowledgeBase>lambdaQuery().orderByDesc(KbKnowledgeBase::getId));
        return R.PageData.of(p.getTotal(), p.getRecords().stream().map(this::toVo).toList(),
                p.getCurrent(), p.getSize());
    }

    public KbVO get(Long kbId) {
        return toVo(requireKb(kbId));
    }

    public KbVO create(CreateReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException("知识库名称不能为空");
        }
        String subject = req.subject() == null || req.subject().isBlank() ? null : req.subject().trim();
        if (subject != null && !KnowledgeConstants.SUBJECTS.contains(subject)) {
            throw new BizException("不支持的科目：" + subject);
        }
        KbKnowledgeBase kb = knowledgeService.create(req.name(), subject, req.description(),
                req.visibility());
        return toVo(kb);
    }

    public KbVO update(Long kbId, UpdateReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        String subject = req.subject();
        if (subject != null && subject.isBlank()) {
            subject = null;
        }
        if (subject != null && !KnowledgeConstants.SUBJECTS.contains(subject.trim())) {
            throw new BizException("不支持的科目：" + subject);
        }
        KbKnowledgeBase kb = knowledgeService.update(kbId, req.name(), subject, req.description(),
                req.visibility(), req.publishStatus());
        return toVo(kb);
    }

    public void delete(Long kbId) {
        knowledgeService.deleteKnowledgeBase(kbId);
    }

    // ---------- 重建与检索测试 ----------

    public RebuildResp rebuildVectors(Long kbId) {
        int count = knowledgeService.reindexKnowledgeBase(kbId);
        return new RebuildResp(count);
    }

    /**
     * 后台检索测试：与真实答疑共用检索核心，但允许指定科目与知识点。
     * 命中范围是“处理完成（READY）”的切片，包含尚未发布的草稿文档，
     * 这样运营可以先验证命中效果再执行发布；学生答疑仍只认 PUBLISHED。
     */
    @Transactional(rollbackFor = Exception.class)
    public RetrievalTestResp retrievalTest(Long kbId, RetrievalTestReq req) {
        requireKb(kbId);
        if (req == null || req.query() == null || req.query().isBlank()) {
            throw new BizException("检索问题不能为空");
        }
        if (req.subject() != null && !req.subject().isBlank()
                && !KnowledgeConstants.SUBJECTS.contains(req.subject().trim())) {
            throw new BizException("不支持的科目：" + req.subject());
        }
        int topK = req.topK() == null || req.topK() <= 0 ? 5 : Math.min(req.topK(), 50);
        List<Long> kpIds = req.knowledgePointIds() == null ? List.of()
                : req.knowledgePointIds().stream().filter(id -> id != null && id > 0).distinct().toList();
        RetrievalService.Query q = new RetrievalService.Query(kbId, req.subject(), kpIds, true, topK, null, true);
        List<RetrievalService.Retrieved> hits = retrievalService.retrieve(q, req.query());

        List<Long> hitKpIds = hits.stream()
                .map(RetrievalService.Retrieved::knowledgePointId)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        Map<Long, String> kpNames = hitKpIds.isEmpty() ? Map.of()
                : knowledgePointMapper.selectList(Wrappers.<KnowledgePoint>lambdaQuery()
                                .in(KnowledgePoint::getId, hitKpIds))
                        .stream()
                        .collect(java.util.stream.Collectors.toMap(
                                KnowledgePoint::getId, KnowledgePoint::getName));
        Map<Long, String> docNames = new HashMap<>();
        if (!hits.isEmpty()) {
            List<Long> docIds = hits.stream().map(RetrievalService.Retrieved::docId).distinct().toList();
            for (KbDocument d : documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                    .in(KbDocument::getId, docIds))) {
                docNames.put(d.getId(), d.getOriginalFilename());
            }
            for (Long docId : docIds) {
                documentMapper.update(null, Wrappers.<KbDocument>lambdaUpdate()
                        .eq(KbDocument::getId, docId)
                        .eq(KbDocument::getStatus, KnowledgeConstants.DOC_READY)
                        .setSql("retrieval_test_version = processing_content_version")
                        .set(KbDocument::getRetrievalTestTime, LocalDateTime.now())
                        .set(KbDocument::getUpdateTime, LocalDateTime.now()));
            }
        }
        List<RetrievalItem> items = hits.stream().map(h -> new RetrievalItem(
                h.knowledgePointId() <= 0 ? null : h.knowledgePointId(),
                kpNames.get(h.knowledgePointId()),
                h.docId(),
                docNames.getOrDefault(h.docId(), h.docName()),
                h.chunkId(),
                h.pageNo() > 0 ? h.pageNo() : null,
                h.score(),
                snippet(h.content(), 200))).toList();
        log.info("检索测试 kbId={}，query={}，命中 {} 条", kbId, req.query(), items.size());
        return new RetrievalTestResp(items);
    }

    private static String snippet(String content, int max) {
        if (content == null) {
            return "";
        }
        String flat = content.replaceAll("\\s+", " ").trim();
        return flat.length() <= max ? flat : flat.substring(0, max) + "…";
    }

    private KbKnowledgeBase requireKb(Long kbId) {
        KbKnowledgeBase kb = kbMapper.selectById(kbId);
        if (kb == null) {
            throw new BizException(404, "知识库不存在：" + kbId);
        }
        return kb;
    }

    private KbVO toVo(KbKnowledgeBase kb) {
        return new KbVO(kb.getId(), kb.getName(), kb.getSubject(), kb.getDescription(),
                kb.getVisibility(), kb.getPublishStatus(), kb.getDocCount(), kb.getStatus(),
                VoSupport.iso(kb.getCreateTime()), VoSupport.iso(kb.getUpdateTime()));
    }
}
