package com.group4.kaoyan.modules.school.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.group4.kaoyan.modules.school.entity.School;
import com.group4.kaoyan.modules.school.entity.SchoolAdmissionStat;
import com.group4.kaoyan.modules.school.entity.SchoolMajor;
import com.group4.kaoyan.modules.school.mapper.SchoolAdmissionStatMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMajorMapper;
import com.group4.kaoyan.modules.school.mapper.SchoolMapper;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.service.SearchIndexDocumentFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

// [精读] 所属任务：全文检索（外部接入点：院校文档索引）。
// [精读] 文件定位：院校与资料切片共用 material 索引（docType=SCHOOL、docId=school:{id}），不新建索引；buildDocs() 只读 MySQL 生成 IndexDoc，indexAll() 与 SearchIndexService.rebuildMaterials 都复用它，避免重建资料索引切别名后院校文档丢失；indexSchool 用于单校同步，searchSchoolIds 在 ES 不可用时返回 null 让调用方退回 MySQL LIKE。
// [精读] 易混：院校文档没有 chunkId，资料搜索分支带 exists:chunkId 过滤，所以不会混进「资料」结果；ES 关闭或未就绪时只跳过、不抛异常。
/**
 * 院校搜索：复用现有 ES 索引，只新增 {@code docType=school} 文档，不新建索引。
 *
 * <p>为什么塞进 material 索引而不是新建一个：契约 §6.3 明确「走现有 ES 索引，
 * 新增 docType=school，不新建索引」。material 索引是 {@code dynamic: strict}，
 * 所以院校文档用到的每个字段都写进了 {@code elasticsearch/kaoyan_material_v1.json}：
 * {@code docId=院校 id}、{@code title=院校名}、{@code content=检索正文}，
 * 以及省市、层次、类型、专业 ID/名称/代码、最近年份院线、招生摘要。
 * 资料搜索那条分支带 {@code exists: chunkId} 过滤，院校文档没有 chunkId，
 * 天然不会污染「资料」搜索结果。</p>
 *
 * <p>ES 没开（{@code kaoyan.search.enabled=false}）或未就绪时不抛异常：
 * 索引侧直接跳过，查询侧返回 {@code null} 让调用方退回 MySQL LIKE，
 * 保证断网/单机演示也能出结果。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchoolSearchIndexService {

    private static final int MAX_HITS = 200;

    private final ElasticsearchSearchClient client;
    private final SearchProperties properties;
    private final SchoolMapper schoolMapper;
    private final SchoolMajorMapper schoolMajorMapper;
    private final SchoolAdmissionStatMapper admissionStatMapper;

    /**
     * 生成全部已发布院校的索引文档（只读 MySQL，不写 ES）。
     *
     * <p>院校文档与资料切片共用 material 索引（契约要求不新建索引），所以资料索引全量重建时
     * 也会调用本方法把院校文档一起写进新索引，避免切别名后院校文档丢失。</p>
     */
    public List<SearchIndexDocumentFactory.IndexDoc> buildDocs() {
        List<School> schools = schoolMapper.selectList(Wrappers.<School>lambdaQuery()
                .eq(School::getDeleted, 0)
                .eq(School::getPublishStatus, "PUBLISHED"));
        if (schools.isEmpty()) {
            return List.of();
        }
        List<SearchIndexDocumentFactory.IndexDoc> docs = new ArrayList<>(schools.size());
        for (School school : schools) {
            docs.add(new SearchIndexDocumentFactory.IndexDoc(
                    "school:" + school.getId(), toSource(school)));
        }
        return docs;
    }

    /** 全量重建院校文档，返回写入条数；ES 未启用时返回 0。只写已发布、未删除的院校。 */
    public int indexAll() {
        if (!available()) {
            return 0;
        }
        String target = writeTarget();
        if (target == null) {
            return 0;
        }
        List<SearchIndexDocumentFactory.IndexDoc> docs = buildDocs();
        if (docs.isEmpty()) {
            return 0;
        }
        List<ElasticsearchSearchClient.BulkDoc> bulkDocs = docs.stream()
                .map(doc -> new ElasticsearchSearchClient.BulkDoc(doc.id(), doc.source()))
                .toList();
        try {
            client.bulk(target, bulkDocs, List.of());
            client.refresh(properties.getMaterialAlias());
            log.info("院校索引重建完成，共 {} 条（docType=SCHOOL，写入 {}）",
                    bulkDocs.size(), target);
            return bulkDocs.size();
        } catch (Exception e) {
            log.warn("院校索引重建失败，下一步退回 MySQL 检索：{}", e.getMessage());
            return 0;
        }
    }

    /** 单校增量同步：发布状态不是 PUBLISHED 时写一条同 id 的文档把旧数据覆盖掉。 */
    public void indexSchool(Long schoolId) {
        if (schoolId == null || !available()) {
            return;
        }
        String target = writeTarget();
        if (target == null) {
            return;
        }
        School school = schoolMapper.selectById(schoolId);
        if (school == null) {
            return;
        }
        Map<String, Object> source = toSource(school);
        if (!"PUBLISHED".equals(school.getPublishStatus()) || Integer.valueOf(1).equals(school.getDeleted())) {
            // 用非 PUBLISHED 状态覆盖，搜索侧过滤 publishStatus=PUBLISHED 即不可见
            source.put("publishStatus", "DRAFT");
        }
        try {
            client.bulk(target,
                    List.of(new ElasticsearchSearchClient.BulkDoc("school:" + schoolId, source)),
                    List.of());
            client.refresh(properties.getMaterialAlias());
        } catch (Exception e) {
            log.warn("单校索引同步失败 schoolId={}：{}", schoolId, e.getMessage());
        }
    }

    /**
     * 关键词召回院校 id（按相关度排序）。
     *
     * @return 有序 id 列表；ES 未启用或查询失败时返回 {@code null}，调用方走 MySQL 兜底
     */
    public List<Long> searchSchoolIds(String keyword) {
        if (keyword == null || keyword.isBlank() || !available()) {
            return null;
        }
        Map<String, Object> bool = new LinkedHashMap<>();
        bool.put("filter", List.of(
                Map.of("term", Map.of("docType", SearchConstants.DOC_TYPE_SCHOOL)),
                Map.of("term", Map.of("publishStatus", SearchConstants.PUBLISHED))));
        // 用短语匹配而不是 best_fields：分词后「四川师范大学」会拆成 四川/师范/大学，
        // 按词命中 60% 就会把「四川大学」也召回，搜索体验直接错位。
        // 短语要求几个词在原文里连续出现，才能做到「搜什么校名出什么校」。
        bool.put("should", List.of(
                Map.of("match_phrase", Map.of("title", Map.of("query", keyword, "boost", 6))),
                Map.of("match_phrase", Map.of("content", Map.of("query", keyword, "boost", 1)))));
        bool.put("minimum_should_match", 1);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("size", MAX_HITS);
        body.put("track_total_hits", false);
        body.put("_source", List.of("docId"));
        body.put("query", Map.of("bool", bool));

        try {
            JsonNode response = client.search(properties.getMaterialAlias(), body);
            Set<Long> ordered = new LinkedHashSet<>();
            for (JsonNode hit : response.path("hits").path("hits")) {
                long schoolId = hit.path("_source").path("docId").asLong(0L);
                if (schoolId > 0) {
                    ordered.add(schoolId);
                }
            }
            return new ArrayList<>(ordered);
        } catch (Exception e) {
            log.warn("院校关键词检索失败，退回 MySQL LIKE：{}", e.getMessage());
            return null;
        }
    }

    private boolean available() {
        if (!client.isEnabled()) {
            return false;
        }
        try {
            return client.ping();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 有写别名写别名，没有就退回读别名；两个别名都还不存在（索引未初始化）时返回 null。
     * 不能直接往别名名上写：ES 会按索引名自动建出一个实体索引，之后全量重建就再也建不出同名别名。
     */
    private String writeTarget() {
        try {
            Set<String> write = client.aliasIndices(properties.getMaterialWriteAlias());
            if (write != null && !write.isEmpty()) {
                return properties.getMaterialWriteAlias();
            }
            Set<String> read = client.aliasIndices(properties.getMaterialAlias());
            if (read != null && !read.isEmpty()) {
                return properties.getMaterialAlias();
            }
        } catch (Exception ignored) {
            // 别名查询失败按未初始化处理
        }
        log.info("资料索引尚未初始化，跳过院校文档写入（先全量重建索引，再调 /api/v1/admin/schools/reindex）");
        return null;
    }

    private Map<String, Object> toSource(School school) {
        List<SchoolMajor> majors = schoolMajorMapper.selectList(Wrappers.<SchoolMajor>lambdaQuery()
                .eq(SchoolMajor::getSchoolId, school.getId())
                .eq(SchoolMajor::getDeleted, 0)
                .orderByAsc(SchoolMajor::getId));
        List<Long> majorIds = majors.stream().map(SchoolMajor::getId).toList();
        List<SchoolAdmissionStat> stats = majorIds.isEmpty() ? List.of()
                : admissionStatMapper.selectList(Wrappers.<SchoolAdmissionStat>lambdaQuery()
                        .in(SchoolAdmissionStat::getSchoolMajorId, majorIds));
        String majorNames = majors.stream()
                .map(SchoolMajor::getMajorName)
                .filter(Objects::nonNull)
                .distinct()
                .reduce((a, b) -> a + "、" + b)
                .orElse("");
        List<String> majorCodes = majors.stream()
                .map(SchoolMajor::getMajorCode)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        StringBuilder content = new StringBuilder();
        content.append(school.getProvince() == null ? "" : school.getProvince());
        if (school.getCity() != null && !school.getCity().equals(school.getProvince())) {
            content.append(' ').append(school.getCity());
        }
        if (school.getLevel() != null) {
            content.append(' ').append(school.getLevel());
        }
        if (!majorNames.isBlank()) {
            content.append(" 招生专业：").append(majorNames);
        }
        if (school.getIntro() != null) {
            content.append(' ').append(school.getIntro());
        }

        Integer latestRetestLine = latestRetestLine(stats);
        String enrollmentSummary = enrollmentSummary(stats);
        if (latestRetestLine != null) {
            content.append(" 最近年份复试线：").append(latestRetestLine).append(" 分");
        }
        if (enrollmentSummary != null) {
            content.append(' ').append(enrollmentSummary);
        }

        Map<String, Object> source = new LinkedHashMap<>();
        source.put("id", "school:" + school.getId());
        source.put("docId", school.getId());
        source.put("title", school.getName());
        source.put("content", content.toString());
        source.put("subjectCode", SearchConstants.SUBJECT_CS408);
        source.put("subjectName", "计算机408");
        source.put("docType", SearchConstants.DOC_TYPE_SCHOOL);
        source.put("resultType", SearchConstants.DOC_TYPE_SCHOOL);
        source.put("publishStatus", school.getPublishStatus());
        // 省市 / 层次 / 类型：前端筛选和卡片展示要用，也便于按地区做 term 过滤
        putIfPresent(source, "province", school.getProvince());
        putIfPresent(source, "city", school.getCity());
        putIfPresent(source, "level", school.getLevel());
        putIfPresent(source, "schoolType", school.getSchoolType());
        // 专业与分数：手册 12.1 要求文档里带上专业 ID / 名称 / 代码、最近年份院线、招生摘要
        if (!majorIds.isEmpty()) {
            source.put("majorIds", majorIds);
        }
        if (!majorNames.isBlank()) {
            source.put("majorNames", majorNames);
        }
        if (!majorCodes.isEmpty()) {
            source.put("majorCodes", majorCodes);
        }
        if (latestRetestLine != null) {
            source.put("latestRetestLine", latestRetestLine);
        }
        if (enrollmentSummary != null) {
            source.put("enrollmentSummary", enrollmentSummary);
        }
        source.put("updatedAt", iso(school.getUpdateTime() == null
                ? school.getCreateTime() : school.getUpdateTime()));
        return source;
    }

    private static void putIfPresent(Map<String, Object> source, String key, String value) {
        if (value != null && !value.isBlank()) {
            source.put(key, value);
        }
    }

    /** 最近一个「有院线」年份的复试线；全是 null 就返回 null，不拿国家线冒充院线 */
    private static Integer latestRetestLine(List<SchoolAdmissionStat> stats) {
        return stats.stream()
                .filter(s -> s.getYear() != null && s.getRetestLine() != null)
                .max(Comparator.comparing(SchoolAdmissionStat::getYear))
                .map(SchoolAdmissionStat::getRetestLine)
                .orElse(null);
    }

    /** 招生人数摘要：取最新年份，计划/录取缺哪个就只说哪个 */
    private static String enrollmentSummary(List<SchoolAdmissionStat> stats) {
        return stats.stream()
                .filter(s -> s.getYear() != null
                        && (s.getPlannedEnrollment() != null || s.getAdmitCount() != null))
                .max(Comparator.comparing(SchoolAdmissionStat::getYear))
                .map(s -> {
                    List<String> parts = new ArrayList<>(2);
                    if (s.getPlannedEnrollment() != null) {
                        parts.add("计划招生 " + s.getPlannedEnrollment() + " 人");
                    }
                    if (s.getAdmitCount() != null) {
                        parts.add("录取 " + s.getAdmitCount() + " 人");
                    }
                    return s.getYear() + " 年" + String.join("，", parts);
                })
                .orElse(null);
    }

    private static String iso(LocalDateTime time) {
        if (time == null) {
            return OffsetDateTime.now(ZoneId.of("Asia/Shanghai")).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        }
        return time.atZone(ZoneId.of("Asia/Shanghai")).toOffsetDateTime()
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }
}
