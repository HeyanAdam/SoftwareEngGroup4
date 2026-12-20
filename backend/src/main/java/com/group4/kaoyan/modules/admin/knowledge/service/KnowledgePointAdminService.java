package com.group4.kaoyan.modules.admin.knowledge.service;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.modules.admin.knowledge.dto.VoSupport;
import com.group4.kaoyan.modules.knowledge.KnowledgeConstants;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.yaml.snakeyaml.Yaml;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 知识点管理（契约 6、11.2）。
 *
 * <p>要点：{@code code} 是稳定 ID，创建后不可修改；父子关系不能成环；
 * 同一知识点下别名唯一；导入按 code 幂等（内容没变就 skipped，不产生多余 update）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgePointAdminService {

    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgePointAliasMapper aliasMapper;
    private final ObjectMapper objectMapper;

    /** 知识点 VO：{@code children} 只在 tree=true 时填充 */
    public record KpVO(Long id, String code, String subject, Long parentId, String name,
                       List<String> aliases, String description, String examRequirement,
                       String difficulty, Integer sort, Integer status, Integer version,
                       String createTime, String updateTime, List<KpVO> children) {
    }

    public record CreateReq(
            @NotBlank(message = "知识点 code 不能为空")
            @Size(max = 64, message = "知识点 code 不能超过 64 位")
            String code,
            @NotBlank(message = "知识点科目不能为空")
            @Size(max = 32, message = "知识点科目不能超过 32 位")
            String subject,
            @Positive(message = "父知识点 ID 必须大于 0")
            Long parentId,
            @Size(max = 64, message = "父知识点 code 不能超过 64 位")
            String parentCode,
            @NotBlank(message = "知识点名称不能为空")
            @Size(max = 100, message = "知识点名称不能超过 100 位")
            String name,
            @Size(max = 2000, message = "知识点描述不能超过 2000 字")
            String description,
            @Size(max = 2000, message = "考试要求不能超过 2000 字")
            String examRequirement,
            @Size(max = 32, message = "难度不能超过 32 位")
            String difficulty,
            @Min(value = 0, message = "排序不能为负数")
            Integer sort,
            @Min(value = 0, message = "状态只能是 0 或 1")
            @Max(value = 1, message = "状态只能是 0 或 1")
            Integer status,
            @Size(max = 50, message = "别名不能超过 50 个")
            List<@NotBlank @Size(max = 100) String> aliases) {
    }

    public record UpdateReq(
            @Size(max = 100, message = "知识点名称不能超过 100 位")
            String name,
            @Positive(message = "父知识点 ID 必须大于 0")
            Long parentId,
            @Size(max = 64, message = "父知识点 code 不能超过 64 位")
            String parentCode,
            @Size(max = 2000, message = "知识点描述不能超过 2000 字")
            String description,
            @Size(max = 2000, message = "考试要求不能超过 2000 字")
            String examRequirement,
            @Size(max = 32, message = "难度不能超过 32 位")
            String difficulty,
            @Min(value = 0, message = "排序不能为负数")
            Integer sort,
            @Min(value = 0, message = "状态只能是 0 或 1")
            @Max(value = 1, message = "状态只能是 0 或 1")
            Integer status,
            @Size(max = 50, message = "别名不能超过 50 个")
            List<@NotBlank @Size(max = 100) String> aliases) {
    }

    public record ImportResult(int created, int updated, int skipped, List<String> errors) {
    }

    // ---------- 查询 ----------

    public List<KpVO> list(String subject, boolean tree) {
        String normalized = subject == null || subject.isBlank() ? null : subject.trim();
        List<KnowledgePoint> points = knowledgePointMapper.selectList(
                Wrappers.<KnowledgePoint>lambdaQuery()
                        .eq(normalized != null, KnowledgePoint::getSubject, normalized)
                        .eq(KnowledgePoint::getStatus, 1)
                        .orderByAsc(KnowledgePoint::getParentId)
                        .orderByAsc(KnowledgePoint::getSort)
                        .orderByAsc(KnowledgePoint::getId));
        Map<Long, List<String>> aliases = aliasesOf(points.stream().map(KnowledgePoint::getId).toList());
        if (!tree) {
            return points.stream().map(p -> toVo(p, aliases.getOrDefault(p.getId(), List.of()), null)).toList();
        }
        Map<Long, KpVO> byId = new LinkedHashMap<>();
        for (KnowledgePoint p : points) {
            byId.put(p.getId(), toVo(p, aliases.getOrDefault(p.getId(), List.of()), new ArrayList<>()));
        }
        List<KpVO> roots = new ArrayList<>();
        for (KpVO vo : byId.values()) {
            if (vo.parentId() != null && byId.containsKey(vo.parentId())) {
                byId.get(vo.parentId()).children().add(vo);
            } else {
                roots.add(vo);
            }
        }
        return roots;
    }

    public KpVO get(Long id) {
        KnowledgePoint p = require(id);
        return toVo(p, aliasesOf(List.of(id)).getOrDefault(id, List.of()), null);
    }

    // ---------- 写 ----------

    @Transactional(rollbackFor = Exception.class)
    public KpVO create(CreateReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        String code = req.code() == null ? null : req.code().trim().toUpperCase();
        if (!KnowledgeConstants.isValidKpCode(code)) {
            throw new BizException("知识点 code 格式非法：数学一用 KP_MATH1_<CALC|LINALG|PROB>_<3位>，"
                    + "其它科目用 KP_<科目>_<模块>_<3位>");
        }
        if (knowledgePointMapper.selectOne(Wrappers.<KnowledgePoint>lambdaQuery()
                .eq(KnowledgePoint::getCode, code)) != null) {
            throw new BizException(409, "知识点 code 已存在：" + code);
        }
        String subject = requireSubject(req.subject());
        if (req.name() == null || req.name().isBlank()) {
            throw new BizException("知识点名称不能为空");
        }
        Long parentId = resolveParent(req.parentId(), req.parentCode(), subject, null);

        KnowledgePoint p = new KnowledgePoint();
        p.setCode(code);
        p.setSubject(subject);
        p.setParentId(parentId);
        p.setName(req.name().trim());
        p.setDescription(req.description());
        p.setExamRequirement(req.examRequirement());
        p.setDifficulty(validateDifficulty(req.difficulty()));
        p.setSort(req.sort() == null ? 0 : req.sort());
        p.setStatus(req.status() == null ? 1 : req.status());
        p.setVersion(0);
        p.setCreateTime(LocalDateTime.now());
        p.setUpdateTime(LocalDateTime.now());
        knowledgePointMapper.insert(p);
        replaceAliases(p.getId(), req.aliases());
        return get(p.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public KpVO update(Long id, UpdateReq req) {
        if (req == null) {
            throw new BizException("请求体不能为空");
        }
        KnowledgePoint exist = require(id);
        Long parentId = req.parentId() != null || req.parentCode() != null
                ? resolveParent(req.parentId(), req.parentCode(), exist.getSubject(), id)
                : exist.getParentId();
        if (req.name() != null && req.name().isBlank()) {
            throw new BizException("知识点名称不能为空");
        }
        knowledgePointMapper.update(null, Wrappers.<KnowledgePoint>lambdaUpdate()
                .eq(KnowledgePoint::getId, id)
                .set(req.name() != null, KnowledgePoint::getName, req.name() == null ? null : req.name().trim())
                .set(KnowledgePoint::getParentId, parentId)
                .set(req.description() != null, KnowledgePoint::getDescription, req.description())
                .set(req.examRequirement() != null, KnowledgePoint::getExamRequirement, req.examRequirement())
                .set(req.difficulty() != null, KnowledgePoint::getDifficulty,
                        req.difficulty() == null ? null : validateDifficulty(req.difficulty()))
                .set(req.sort() != null, KnowledgePoint::getSort, req.sort())
                .set(req.status() != null, KnowledgePoint::getStatus, req.status())
                .setSql("version = version + 1")
                .set(KnowledgePoint::getUpdateTime, LocalDateTime.now()));
        if (req.aliases() != null) {
            replaceAliases(id, req.aliases());
        }
        return get(id);
    }

    // ---------- 导入 ----------

    /**
     * 导入 YAML 或 JSON 清单。
     *
     * <p>支持三种形态：顶层数组、{@code {"items": [...]}}、YAML 列表。
     * 以 {@code code} 为主键幂等：不存在则新建；已存在且内容完全一致则 skipped；
     * 已存在但内容有变化则 updated。</p>
     */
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
            String code = str(item.get("code"));
            try {
                if (code == null || code.isBlank()) {
                    throw new BizException("第 " + (i + 1) + " 条缺少 code");
                }
                code = code.trim().toUpperCase();
                if (!KnowledgeConstants.isValidKpCode(code)) {
                    throw new BizException("第 " + (i + 1) + " 条 code 格式非法：" + code);
                }
                String subject = requireSubject(str(item.get("subject")));
                String name = str(item.get("name"));
                if (name == null || name.isBlank()) {
                    throw new BizException("第 " + (i + 1) + " 条缺少 name");
                }
                // 未提供 aliases 时保留库里已有别名，避免导入把别名清空
                List<String> aliases = item.containsKey("aliases") ? strings(item.get("aliases")) : null;
                KnowledgePoint exist = knowledgePointMapper.selectOne(
                        Wrappers.<KnowledgePoint>lambdaQuery().eq(KnowledgePoint::getCode, code));
                if (exist == null) {
                    CreateReq req = new CreateReq(code, subject,
                            toLong(item.get("parentId")), str(item.get("parentCode")), name,
                            str(item.get("description")), str(item.get("examRequirement")),
                            str(item.get("difficulty")), toInt(item.get("sort")),
                            toInt(item.get("status")), aliases);
                    knowledgePointMapper.insert(buildEntity(req, subject, resolveParent(
                            req.parentId(), req.parentCode(), subject, null)));
                    KnowledgePoint saved = knowledgePointMapper.selectOne(
                            Wrappers.<KnowledgePoint>lambdaQuery().eq(KnowledgePoint::getCode, code));
                    replaceAliases(saved.getId(), aliases == null ? List.of() : aliases);
                    created++;
                } else {
                    boolean changed = applyImport(exist, item, name, subject, aliases);
                    if (changed) {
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
        log.info("知识点导入完成 created={} updated={} skipped={} errors={}",
                created, updated, skipped, errors.size());
        return new ImportResult(created, updated, skipped, errors);
    }

    /** 返回 true 表示有字段变化并已写库 */
    private boolean applyImport(KnowledgePoint exist, Map<String, Object> item, String name,
                                String subject, List<String> aliases) {
        Long parentId = item.containsKey("parentId") || item.containsKey("parentCode")
                ? resolveParent(toLong(item.get("parentId")), str(item.get("parentCode")), subject, exist.getId())
                : exist.getParentId();
        String description = item.containsKey("description") ? str(item.get("description")) : exist.getDescription();
        String requirement = item.containsKey("examRequirement")
                ? str(item.get("examRequirement")) : exist.getExamRequirement();
        String difficulty = item.containsKey("difficulty")
                ? validateDifficulty(str(item.get("difficulty"))) : exist.getDifficulty();
        Integer sort = item.containsKey("sort") ? toInt(item.get("sort")) : exist.getSort();
        Integer status = item.containsKey("status") ? toInt(item.get("status")) : exist.getStatus();
        List<String> existedAliases = aliasesOf(List.of(exist.getId())).getOrDefault(exist.getId(), List.of());
        boolean aliasesProvided = aliases != null;
        List<String> targetAliases = aliasesProvided ? aliases : existedAliases;

        boolean changed = !Objects.equals(exist.getName(), name)
                || !Objects.equals(exist.getParentId(), parentId)
                || !Objects.equals(exist.getDescription(), description)
                || !Objects.equals(exist.getExamRequirement(), requirement)
                || !Objects.equals(exist.getDifficulty(), difficulty)
                || !Objects.equals(exist.getSort(), sort)
                || !Objects.equals(exist.getStatus(), status)
                || !new LinkedHashSet<>(existedAliases).equals(new LinkedHashSet<>(targetAliases));
        if (!changed) {
            return false;
        }
        knowledgePointMapper.update(null, Wrappers.<KnowledgePoint>lambdaUpdate()
                .eq(KnowledgePoint::getId, exist.getId())
                .set(KnowledgePoint::getName, name)
                .set(KnowledgePoint::getParentId, parentId)
                .set(KnowledgePoint::getDescription, description)
                .set(KnowledgePoint::getExamRequirement, requirement)
                .set(KnowledgePoint::getDifficulty, difficulty)
                .set(KnowledgePoint::getSort, sort == null ? 0 : sort)
                .set(KnowledgePoint::getStatus, status == null ? 1 : status)
                .setSql("version = version + 1")
                .set(KnowledgePoint::getUpdateTime, LocalDateTime.now()));
        if (aliasesProvided && !new LinkedHashSet<>(existedAliases).equals(new LinkedHashSet<>(targetAliases))) {
            replaceAliases(exist.getId(), targetAliases);
        }
        return true;
    }

    private KnowledgePoint buildEntity(CreateReq req, String subject, Long parentId) {
        KnowledgePoint p = new KnowledgePoint();
        p.setCode(req.code().trim().toUpperCase());
        p.setSubject(subject);
        p.setParentId(parentId);
        p.setName(req.name().trim());
        p.setDescription(req.description());
        p.setExamRequirement(req.examRequirement());
        p.setDifficulty(validateDifficulty(req.difficulty()));
        p.setSort(req.sort() == null ? 0 : req.sort());
        p.setStatus(req.status() == null ? 1 : req.status());
        p.setVersion(0);
        p.setCreateTime(LocalDateTime.now());
        p.setUpdateTime(LocalDateTime.now());
        return p;
    }

    // ---------- 内部 ----------

    private Long resolveParent(Long parentId, String parentCode, String subject, Long selfId) {
        Long resolved = parentId;
        if (resolved == null && parentCode != null && !parentCode.isBlank()) {
            KnowledgePoint parent = knowledgePointMapper.selectOne(Wrappers.<KnowledgePoint>lambdaQuery()
                    .eq(KnowledgePoint::getCode, parentCode.trim().toUpperCase()));
            if (parent == null) {
                throw new BizException("父知识点不存在：" + parentCode);
            }
            resolved = parent.getId();
        }
        if (resolved == null) {
            return null;
        }
        if (resolved <= 0) {
            throw new BizException("父知识点 ID 非法：" + resolved);
        }
        if (selfId != null && resolved.equals(selfId)) {
            throw new BizException("父知识点不能是自己");
        }
        KnowledgePoint parent = knowledgePointMapper.selectById(resolved);
        if (parent == null) {
            throw new BizException(404, "父知识点不存在：" + resolved);
        }
        if (!Objects.equals(parent.getSubject(), subject)) {
            throw new BizException("父知识点科目不一致：" + parent.getSubject());
        }
        if (selfId != null && isDescendant(resolved, selfId)) {
            throw new BizException("父知识点不能是当前知识点的子节点，父子关系不能成环");
        }
        return resolved;
    }

    /** 从 candidate 沿 parent 向上走，若遇到 selfId 说明会成环 */
    private boolean isDescendant(Long candidateId, Long selfId) {
        Long cursor = candidateId;
        int guard = 0;
        while (cursor != null && guard++ < 64) {
            if (cursor.equals(selfId)) {
                return true;
            }
            KnowledgePoint p = knowledgePointMapper.selectById(cursor);
            if (p == null) {
                return false;
            }
            cursor = p.getParentId();
        }
        return false;
    }

    private String requireSubject(String subject) {
        String s = subject == null ? null : subject.trim();
        if (s == null || s.isEmpty()) {
            throw new BizException("subject 不能为空");
        }
        if (!KnowledgeConstants.SUBJECTS.contains(s)) {
            throw new BizException("不支持的科目：" + s);
        }
        return s;
    }

    private String validateDifficulty(String difficulty) {
        if (difficulty == null || difficulty.isBlank()) {
            return null;
        }
        String v = difficulty.trim().toUpperCase();
        if (!KnowledgeConstants.DIFFICULTIES.contains(v)) {
            throw new BizException("难度非法：" + difficulty);
        }
        return v;
    }

    private void replaceAliases(Long kpId, List<String> aliases) {
        aliasMapper.delete(Wrappers.<KnowledgePointAlias>lambdaQuery()
                .eq(KnowledgePointAlias::getKnowledgePointId, kpId));
        if (aliases == null) {
            return;
        }
        Set<String> distinct = new LinkedHashSet<>();
        for (String a : aliases) {
            if (a != null && !a.isBlank()) {
                distinct.add(a.trim());
            }
        }
        for (String a : distinct) {
            KnowledgePointAlias entity = new KnowledgePointAlias();
            entity.setKnowledgePointId(kpId);
            entity.setAlias(a);
            aliasMapper.insert(entity);
        }
    }

    private Map<Long, List<String>> aliasesOf(List<Long> kpIds) {
        Map<Long, List<String>> map = new HashMap<>();
        if (kpIds == null || kpIds.isEmpty()) {
            return map;
        }
        List<KnowledgePointAlias> all = aliasMapper.selectList(Wrappers.<KnowledgePointAlias>lambdaQuery()
                .in(KnowledgePointAlias::getKnowledgePointId, kpIds));
        for (KnowledgePointAlias a : all) {
            map.computeIfAbsent(a.getKnowledgePointId(), k -> new ArrayList<>()).add(a.getAlias());
        }
        return map;
    }

    private KnowledgePoint require(Long id) {
        KnowledgePoint p = knowledgePointMapper.selectById(id);
        if (p == null) {
            throw new BizException(404, "知识点不存在：" + id);
        }
        return p;
    }

    private KpVO toVo(KnowledgePoint p, List<String> aliases, List<KpVO> children) {
        return new KpVO(p.getId(), p.getCode(), p.getSubject(), p.getParentId(), p.getName(),
                aliases, p.getDescription(), p.getExamRequirement(), p.getDifficulty(), p.getSort(),
                p.getStatus(), p.getVersion(), VoSupport.iso(p.getCreateTime()),
                VoSupport.iso(p.getUpdateTime()), children);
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

    private static String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private static Long toLong(Object v) {
        if (v == null || String.valueOf(v).isBlank()) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new BizException("数值字段非法：" + v);
        }
    }

    private static Integer toInt(Object v) {
        Long l = toLong(v);
        return l == null ? null : l.intValue();
    }

    private static List<String> strings(Object v) {
        if (v == null) {
            return List.of();
        }
        if (v instanceof List<?> list) {
            List<String> out = new ArrayList<>();
            for (Object one : list) {
                if (one != null) {
                    out.add(String.valueOf(one));
                }
            }
            return out;
        }
        String s = String.valueOf(v);
        return s.isBlank() ? List.of() : List.of(s);
    }
}
