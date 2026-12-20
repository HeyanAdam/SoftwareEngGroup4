package com.group4.kaoyan.modules.admin.knowledge.service;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.modules.admin.knowledge.dto.VoSupport;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionKnowledgePointMapper;
import com.group4.kaoyan.modules.knowledge.mapper.QuestionMapper;
import com.group4.kaoyan.modules.questionbank.service.QuestionBankMatchService;
import com.group4.kaoyan.modules.search.sync.SearchIndexSyncProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yaml.snakeyaml.Yaml;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 题库管理（契约 8、11.5）。
 *
 * <p>推荐条件：{@code review_status = APPROVED}、{@code publish_status = PUBLISHED}、
 * 且至少挂一个 PRIMARY 知识点，缺一不可。</p>
 */
// [精读] 所属任务：全文检索（外部接入点：题库管理写侧同步）。
// [精读] 文件定位：题目编辑、审核通过、发布、删除及批量导入后调用 SearchIndexSyncProducer.questionUpsert / questionDelete 写 sys_message_outbox，经 RabbitMQ 由 SearchIndexSyncConsumer 写 ES；只有 APPROVED + PUBLISHED + 有 PRIMARY 知识点的题目才真正进入索引。
@Slf4j
@Service
@RequiredArgsConstructor
public class QuestionAdminService {

    private final QuestionMapper questionMapper;
    private final QuestionKnowledgePointMapper questionKpMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final ObjectMapper objectMapper;
    private final SearchIndexSyncProducer searchIndexSyncProducer;
    private final QuestionBankMatchService questionBankMatchService;

    public record KpLink(Long id, String relationType) {
    }

    public record QuestionVO(Long id, String questionCode, String subject, String type,
                             String difficulty, String stem, JsonNode options, String answer,
                             String explanation, String sourceName, List<KpLink> knowledgePoints,
                             String reviewStatus, String publishStatus, Integer version,
                             String createTime, String updateTime) {
    }

    public record SaveReq(
            @NotBlank(message = "题号不能为空")
            @Size(max = 64, message = "题号不能超过 64 位")
            String questionCode,
            @NotBlank(message = "科目不能为空")
            @Size(max = 32, message = "科目不能超过 32 位")
            String subject,
            @NotBlank(message = "题型不能为空")
            @Size(max = 32, message = "题型不能超过 32 位")
            String type,
            @NotBlank(message = "难度不能为空")
            @Size(max = 32, message = "难度不能超过 32 位")
            String difficulty,
            @NotBlank(message = "题干不能为空")
            @Size(max = 50000, message = "题干不能超过 50000 字")
            String stem,
            JsonNode options,
            @Size(max = 50000, message = "答案不能超过 50000 字")
            String answer,
            @Size(max = 50000, message = "解析不能超过 50000 字")
            String explanation,
            @Size(max = 255, message = "来源名称不能超过 255 位")
            String sourceName,
            @Size(max = 100, message = "关联知识点不能超过 100 个")
            List<@Positive Long> knowledgePointIds,
            @Size(max = 100, message = "关联知识点不能超过 100 个")
            List<KpLink> knowledgePoints) {
    }

    public record ImportResult(int created, int updated, int skipped, List<String> errors) {
    }

    public record BatchResult(int requested, int processed, int skipped, List<String> errors) {
    }

    // ---------- 查询 ----------

    public R.PageData<QuestionVO> list(long pageNum, long pageSize, String subject,
                                       String reviewStatus, String publishStatus) {
        IPage<Question> p = questionMapper.selectPage(
                new Page<>(Math.max(1, pageNum), Math.max(1, Math.min(200, pageSize))),
                Wrappers.<Question>lambdaQuery()
                        .eq(subject != null && !subject.isBlank(), Question::getSubject, subject)
                        .eq(reviewStatus != null && !reviewStatus.isBlank(),
                                Question::getReviewStatus, reviewStatus)
                        .eq(publishStatus != null && !publishStatus.isBlank(),
                                Question::getPublishStatus, publishStatus)
                        .orderByDesc(Question::getId));
        return R.PageData.of(p.getTotal(), p.getRecords().stream().map(this::toVo).toList(),
                p.getCurrent(), p.getSize());
    }

    public QuestionVO get(Long id) {
        return toVo(require(id));
    }

    /** 推荐候选：只返回 APPROVED + PUBLISHED + 有 PRIMARY 知识点的题目 */
    public List<Question> recommendable(String subject, List<Long> knowledgePointIds, int limit) {
        List<Question> questions = questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(subject != null && !subject.isBlank(), Question::getSubject, subject)
                .eq(Question::getReviewStatus, KnowledgeConstants.REVIEW_APPROVED)
                .eq(Question::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .last("LIMIT " + Math.max(1, Math.min(limit, 200))));
        if (knowledgePointIds == null || knowledgePointIds.isEmpty()) {
            return questions.stream().filter(q -> hasPrimary(q.getId())).toList();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        Set<Long> matched = new LinkedHashSet<>(questionKpMapper.selectList(
                        Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                                .in(QuestionKnowledgePoint::getQuestionId, ids)
                                .in(QuestionKnowledgePoint::getKnowledgePointId, knowledgePointIds)
                                .eq(QuestionKnowledgePoint::getRelationType, KnowledgeConstants.RELATION_PRIMARY))
                .stream().map(QuestionKnowledgePoint::getQuestionId).toList());
        return questions.stream().filter(q -> matched.contains(q.getId())).toList();
    }

    // ---------- 写 ----------

    @Transactional(rollbackFor = Exception.class)
    public QuestionVO create(SaveReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        String code = req.questionCode() == null ? null : req.questionCode().trim().toUpperCase();
        if (code == null || code.isEmpty()) {
            throw new BizException("questionCode 不能为空");
        }
        if (questionMapper.selectOne(Wrappers.<Question>lambdaQuery()
                .eq(Question::getQuestionCode, code)) != null) {
            throw new BizException(409, "题号已存在：" + code);
        }
        Question q = build(new Question(), req, code);
        q.setReviewStatus(KnowledgeConstants.REVIEW_DRAFT);
        q.setPublishStatus(KnowledgeConstants.PUBLISH_DRAFT);
        q.setVersion(0);
        q.setCreateTime(LocalDateTime.now());
        q.setUpdateTime(LocalDateTime.now());
        questionMapper.insert(q);
        replaceLinks(q.getId(), req);
        return get(q.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public QuestionVO update(Long id, SaveReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        Question exist = require(id);
        Question q = build(exist, req, exist.getQuestionCode());
        q.setId(id);
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, id)
                .set(Question::getSubject, q.getSubject())
                .set(Question::getType, q.getType())
                .set(Question::getDifficulty, q.getDifficulty())
                .set(Question::getStem, q.getStem())
                .set(Question::getOptionsJson, q.getOptionsJson())
                .set(Question::getAnswer, q.getAnswer())
                .set(Question::getExplanation, q.getExplanation())
                .set(Question::getSourceName, q.getSourceName())
                .setSql("version = version + 1")
                .set(Question::getUpdateTime, LocalDateTime.now()));
        replaceLinks(id, req);
        searchIndexSyncProducer.questionUpsert(id);
        questionBankMatchService.invalidate();
        return get(id);
    }

    /** 审核通过；已通过则幂等返回 */
    @Transactional(rollbackFor = Exception.class)
    public QuestionVO approve(Long id) {
        Question q = require(id);
        if (KnowledgeConstants.REVIEW_APPROVED.equals(q.getReviewStatus())) {
            return toVo(q);
        }
        approveRecord(q);
        questionBankMatchService.invalidate();
        log.info("题目审核通过 questionId={}", id);
        return get(id);
    }

    /** 批量审核通过；逐题复用单题状态机，已通过题目记为跳过。 */
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchApprove(List<Long> rawIds) {
        List<Long> ids = normalizeBatchIds(rawIds);
        int processed = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (Long id : ids) {
            Question q = questionMapper.selectById(id);
            if (q == null) {
                errors.add("题目 " + id + "：题目不存在");
                continue;
            }
            if (KnowledgeConstants.REVIEW_APPROVED.equals(q.getReviewStatus())) {
                skipped++;
                continue;
            }
            approveRecord(q);
            processed++;
            log.info("批量审核通过 questionId={}", id);
        }
        if (processed > 0) {
            questionBankMatchService.invalidate();
        }
        return new BatchResult(ids.size(), processed, skipped, errors);
    }

    private void approveRecord(Question q) {
        Long id = q.getId();
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, id)
                .set(Question::getReviewStatus, KnowledgeConstants.REVIEW_APPROVED)
                .setSql("version = version + 1")
                .set(Question::getUpdateTime, LocalDateTime.now()));
        searchIndexSyncProducer.questionUpsert(id);
    }

    /** 发布；必须已审核通过且至少一个 PRIMARY 知识点 */
    @Transactional(rollbackFor = Exception.class)
    public QuestionVO publish(Long id) {
        Question q = require(id);
        if (KnowledgeConstants.PUBLISH_PUBLISHED.equals(q.getPublishStatus())) {
            return toVo(q);
        }
        if (!KnowledgeConstants.REVIEW_APPROVED.equals(q.getReviewStatus())) {
            throw new BizException("题目未审核通过，不能发布");
        }
        validatePublishable(q);
        publishRecord(q);
        questionBankMatchService.invalidate();
        log.info("题目已发布 questionId={}", id);
        return get(id);
    }

    /** 批量发布；未审核、缺主知识点或不存在时记录失败项，不阻断其他合法题目。 */
    @Transactional(rollbackFor = Exception.class)
    public BatchResult batchPublish(List<Long> rawIds) {
        List<Long> ids = normalizeBatchIds(rawIds);
        int processed = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (Long id : ids) {
            Question q = questionMapper.selectById(id);
            if (q == null) {
                errors.add("题目 " + id + "：题目不存在");
                continue;
            }
            if (KnowledgeConstants.PUBLISH_PUBLISHED.equals(q.getPublishStatus())) {
                skipped++;
                continue;
            }
            if (!KnowledgeConstants.REVIEW_APPROVED.equals(q.getReviewStatus())) {
                errors.add("题目 " + id + "：题目未审核通过，不能发布");
                continue;
            }
            if (!hasPrimary(id)) {
                errors.add("题目 " + id + "：至少需要一个 PRIMARY 知识点");
                continue;
            }
            publishRecord(q);
            processed++;
            log.info("批量发布题目 questionId={}", id);
        }
        if (processed > 0) {
            questionBankMatchService.invalidate();
        }
        return new BatchResult(ids.size(), processed, skipped, errors);
    }

    private void validatePublishable(Question q) {
        if (!hasPrimary(q.getId())) {
            throw new BizException("题目至少需要一个 PRIMARY 知识点，不能发布");
        }
    }

    private void publishRecord(Question q) {
        Long id = q.getId();
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, id)
                .set(Question::getPublishStatus, KnowledgeConstants.PUBLISH_PUBLISHED)
                .setSql("version = version + 1")
                .set(Question::getUpdateTime, LocalDateTime.now()));
        searchIndexSyncProducer.questionUpsert(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        require(id);
        questionKpMapper.deleteByQuestionId(id);
        questionMapper.deleteById(id);
        searchIndexSyncProducer.questionDelete(id);
        questionBankMatchService.invalidate();
    }

    // ---------- 导入 ----------

    @Transactional(rollbackFor = Exception.class)
    public ImportResult importItems(String body) {
        List<Map<String, Object>> items = parseItems(body);
        if (items.isEmpty()) {
            throw new BizException("导入清单为空");
        }
        int created = 0;
        int updated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> item = items.get(i);
            try {
                String code = str(item.get("questionCode"));
                if (code == null || code.isBlank()) {
                    throw new BizException("第 " + (i + 1) + " 条缺少 questionCode");
                }
                code = code.trim().toUpperCase();
                Question exist = questionMapper.selectOne(Wrappers.<Question>lambdaQuery()
                        .eq(Question::getQuestionCode, code));
                SaveReq req = toReq(item);
                if (exist == null) {
                    Question q = build(new Question(), req, code);
                    q.setReviewStatus(KnowledgeConstants.REVIEW_DRAFT);
                    q.setPublishStatus(KnowledgeConstants.PUBLISH_DRAFT);
                    q.setVersion(0);
                    q.setCreateTime(LocalDateTime.now());
                    q.setUpdateTime(LocalDateTime.now());
                    questionMapper.insert(q);
                    replaceLinks(q.getId(), req);
                    searchIndexSyncProducer.questionUpsert(q.getId());
                    created++;
                } else {
                    boolean changed = applyImport(exist, req);
                    if (changed) {
                        searchIndexSyncProducer.questionUpsert(exist.getId());
                        updated++;
                    } else {
                        skipped++;
                    }
                }
            } catch (BizException e) {
                errors.add(e.getMessage());
            } catch (Exception e) {
                errors.add("第 " + (i + 1) + " 条导入失败：" + e.getMessage());
            }
        }
        log.info("题目导入完成 created={} updated={} skipped={} errors={}",
                created, updated, skipped, errors.size());
        questionBankMatchService.invalidate();
        return new ImportResult(created, updated, skipped, errors);
    }

    private boolean applyImport(Question exist, SaveReq req) {
        String subject = req.subject() == null ? exist.getSubject() : req.subject();
        String type = req.type() == null ? exist.getType() : req.type();
        String difficulty = req.difficulty() == null ? exist.getDifficulty() : req.difficulty();
        String stem = req.stem() == null ? exist.getStem() : req.stem();
        String optionsJson = req.options() == null ? exist.getOptionsJson() : jsonOf(req.options());
        String answer = req.answer() == null ? exist.getAnswer() : req.answer();
        String explanation = req.explanation() == null ? exist.getExplanation() : req.explanation();
        String sourceName = req.sourceName() == null ? exist.getSourceName() : req.sourceName();
        List<Long> wanted = requestedKpIds(req);
        List<Long> existed = primaryAndAllKpIds(exist.getId());
        boolean changed = !Objects.equals(exist.getSubject(), subject)
                || !Objects.equals(exist.getType(), type)
                || !Objects.equals(exist.getDifficulty(), difficulty)
                || !Objects.equals(exist.getStem(), stem)
                || !Objects.equals(exist.getOptionsJson(), optionsJson)
                || !Objects.equals(exist.getAnswer(), answer)
                || !Objects.equals(exist.getExplanation(), explanation)
                || !Objects.equals(exist.getSourceName(), sourceName)
                || !new LinkedHashSet<>(existed).equals(new LinkedHashSet<>(wanted));
        if (!changed) {
            return false;
        }
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, exist.getId())
                .set(Question::getSubject, subject)
                .set(Question::getType, type)
                .set(Question::getDifficulty, difficulty)
                .set(Question::getStem, stem)
                .set(Question::getOptionsJson, optionsJson)
                .set(Question::getAnswer, answer)
                .set(Question::getExplanation, explanation)
                .set(Question::getSourceName, sourceName)
                .setSql("version = version + 1")
                .set(Question::getUpdateTime, LocalDateTime.now()));
        replaceLinks(exist.getId(), req);
        return true;
    }

    // ---------- 内部 ----------

    private Question build(Question target, SaveReq req, String code) {
        String subject = req.subject() == null || req.subject().isBlank()
                ? KnowledgeConstants.SUBJECT_MATH1
                : KnowledgeConstants.normalizeSubject(req.subject());
        if (!KnowledgeConstants.SUBJECTS.contains(subject)) {
            throw new BizException("不支持的科目：" + req.subject());
        }
        String type = req.type() == null ? null : req.type().trim().toUpperCase();
        if (type == null || !KnowledgeConstants.QUESTION_TYPES.contains(type)) {
            throw new BizException("题目类型非法：" + req.type());
        }
        String difficulty = req.difficulty() == null ? null : req.difficulty().trim().toUpperCase();
        if (difficulty == null || !KnowledgeConstants.DIFFICULTIES.contains(difficulty)) {
            throw new BizException("难度非法：" + req.difficulty());
        }
        if (req.stem() == null || req.stem().isBlank()) {
            throw new BizException("题干不能为空");
        }
        if (req.answer() == null || req.answer().isBlank()) {
            throw new BizException("答案不能为空");
        }
        if (req.explanation() == null || req.explanation().isBlank()) {
            throw new BizException("解析不能为空");
        }
        if (isChoice(type) && req.options() == null && target.getOptionsJson() == null) {
            throw new BizException("选择题必须提供 options");
        }
        target.setQuestionCode(code);
        target.setSubject(subject);
        target.setType(type);
        target.setDifficulty(difficulty);
        target.setStem(req.stem().trim());
        target.setOptionsJson(req.options() == null ? target.getOptionsJson() : jsonOf(req.options()));
        target.setAnswer(req.answer().trim());
        target.setExplanation(req.explanation().trim());
        target.setSourceName(req.sourceName());
        return target;
    }

    private static boolean isChoice(String type) {
        return "SINGLE_CHOICE".equals(type) || "MULTIPLE_CHOICE".equals(type);
    }

    private String jsonOf(JsonNode node) {
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            throw new BizException("options 序列化失败：" + e.getMessage());
        }
    }

    /** 重建题目知识点关系；未显式给关系时按 PRIMARY 处理 */
    private void replaceLinks(Long questionId, SaveReq req) {
        List<KpLink> links = req.knowledgePoints();
        List<Long> ids = req.knowledgePointIds();
        questionKpMapper.deleteByQuestionId(questionId);
        if (links != null && !links.isEmpty()) {
            for (KpLink link : links) {
                insertLink(questionId, link.id(), link.relationType());
            }
        } else if (ids != null) {
            for (Long id : ids) {
                insertLink(questionId, id, KnowledgeConstants.RELATION_PRIMARY);
            }
        }
    }

    private void insertLink(Long questionId, Long kpId, String relationType) {
        if (kpId == null || kpId <= 0) {
            throw new BizException("知识点 ID 非法：" + kpId);
        }
        if (knowledgePointMapper.selectById(kpId) == null) {
            throw new BizException(404, "知识点不存在：" + kpId);
        }
        String type = relationType == null ? KnowledgeConstants.RELATION_PRIMARY
                : relationType.trim().toUpperCase();
        if (!KnowledgeConstants.RELATION_TYPES.contains(type)) {
            throw new BizException("关系类型非法：" + relationType);
        }
        if (questionKpMapper.selectOne(Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                .eq(QuestionKnowledgePoint::getQuestionId, questionId)
                .eq(QuestionKnowledgePoint::getKnowledgePointId, kpId)) != null) {
            return;
        }
        QuestionKnowledgePoint entity = new QuestionKnowledgePoint();
        entity.setQuestionId(questionId);
        entity.setKnowledgePointId(kpId);
        entity.setRelationType(type);
        entity.setWeight(BigDecimal.ONE);
        questionKpMapper.insert(entity);
    }

    private boolean hasPrimary(Long questionId) {
        return questionKpMapper.selectCount(Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                .eq(QuestionKnowledgePoint::getQuestionId, questionId)
                .eq(QuestionKnowledgePoint::getRelationType, KnowledgeConstants.RELATION_PRIMARY)) > 0;
    }

    private List<Long> primaryAndAllKpIds(Long questionId) {
        return questionKpMapper.selectList(Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                        .eq(QuestionKnowledgePoint::getQuestionId, questionId))
                .stream().map(QuestionKnowledgePoint::getKnowledgePointId).toList();
    }

    private List<Long> requestedKpIds(SaveReq req) {
        if (req.knowledgePoints() != null && !req.knowledgePoints().isEmpty()) {
            return req.knowledgePoints().stream().map(KpLink::id).toList();
        }
        return req.knowledgePointIds() == null ? List.of() : req.knowledgePointIds();
    }

    private Question require(Long id) {
        Question q = questionMapper.selectById(id);
        if (q == null) {
            throw new BizException(404, "题目不存在：" + id);
        }
        return q;
    }

    private static List<Long> normalizeBatchIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw new BizException("请选择要处理的题目");
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : rawIds) {
            if (id != null) {
                unique.add(id);
            }
        }
        if (unique.isEmpty()) {
            throw new BizException("请选择要处理的题目");
        }
        if (unique.size() > 200) {
            throw new BizException("单次批量操作最多 200 道题");
        }
        return new ArrayList<>(unique);
    }

    private QuestionVO toVo(Question q) {
        List<QuestionKnowledgePoint> links = questionKpMapper.selectList(
                Wrappers.<QuestionKnowledgePoint>lambdaQuery()
                        .eq(QuestionKnowledgePoint::getQuestionId, q.getId()));
        List<KpLink> kpLinks = links.stream()
                .map(l -> new KpLink(l.getKnowledgePointId(), l.getRelationType())).toList();
        JsonNode options = null;
        if (q.getOptionsJson() != null && !q.getOptionsJson().isBlank()) {
            try {
                options = objectMapper.readTree(q.getOptionsJson());
            } catch (Exception e) {
                log.warn("题目 {} options_json 解析失败：{}", q.getId(), e.getMessage());
            }
        }
        return new QuestionVO(q.getId(), q.getQuestionCode(), q.getSubject(), q.getType(),
                q.getDifficulty(), q.getStem(), options, q.getAnswer(), q.getExplanation(),
                q.getSourceName(), kpLinks, q.getReviewStatus(), q.getPublishStatus(), q.getVersion(),
                VoSupport.iso(q.getCreateTime()), VoSupport.iso(q.getUpdateTime()));
    }

    // ---------- 清单解析 ----------

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> parseItems(String body) {
        if (body == null || body.isBlank()) {
            return List.of();
        }
        String trimmed = body.trim();
        try {
            JsonNode node;
            if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
                node = objectMapper.readTree(trimmed);
            } else {
                Object yaml = new Yaml().load(trimmed);
                node = objectMapper.valueToTree(yaml);
            }
            JsonNode array = node.isArray() ? node : node.get("items");
            if (array == null || !array.isArray()) {
                throw new BizException("导入清单必须是数组，或包含 items 数组的对象");
            }
            List<Map<String, Object>> items = new ArrayList<>();
            for (JsonNode one : array) {
                items.add(objectMapper.convertValue(one, Map.class));
            }
            return items;
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("导入清单解析失败：" + e.getMessage());
        }
    }

    private SaveReq toReq(Map<String, Object> item) {
        JsonNode options = null;
        Object rawOptions = item.get("options");
        if (rawOptions != null) {
            options = objectMapper.valueToTree(rawOptions);
        }
        List<Long> kpIds = new ArrayList<>();
        Object rawIds = item.get("knowledgePointIds");
        if (rawIds instanceof List<?> list) {
            for (Object one : list) {
                if (one != null) {
                    kpIds.add(Long.parseLong(String.valueOf(one)));
                }
            }
        }
        List<KpLink> links = new ArrayList<>();
        Object rawLinks = item.get("knowledgePoints");
        if (rawLinks instanceof List<?> list) {
            for (Object one : list) {
                if (one instanceof Map<?, ?> map) {
                    Object id = map.get("id");
                    Object type = map.get("relationType");
                    if (id != null) {
                        links.add(new KpLink(Long.parseLong(String.valueOf(id)),
                                type == null ? KnowledgeConstants.RELATION_PRIMARY : String.valueOf(type)));
                    }
                }
            }
        }
        return new SaveReq(str(item.get("questionCode")), str(item.get("subject")),
                str(item.get("type")), str(item.get("difficulty")), str(item.get("stem")),
                options, str(item.get("answer")), str(item.get("explanation")),
                str(item.get("sourceName")), kpIds.isEmpty() ? null : kpIds,
                links.isEmpty() ? null : links);
    }

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }
}
