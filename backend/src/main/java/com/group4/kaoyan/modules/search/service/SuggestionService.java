// [精读] 所属任务：全文检索（搜索框联想）。
// [精读] 文件定位：GET /search/suggestions 的实现；只查 ES 不查 MySQL：①ES completion suggester 查知识点/资料标题（带 subject context，权重 100/60）；②SearchCorrectionService 给纠错词；③最近/热门搜索由 SearchHistoryService 提供，但当前版本不再混入联想以保持联想项与输入字面相关。
// [精读] 结果处理：按 text 去重；跳过与输入完全相同或与纠错词相同的条目；纠错项由后端排在 items 第一位（kind=CORRECTION）；highlight 由服务端在命中的前缀上补 <em>。
package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 搜索框联想只返回与当前输入有关的已发布内容（知识点、资料标题）及受控词表纠错。
 * 最近搜索与热门搜索在搜索首页单独展示，不再混入内容联想，避免“二重”下面出现
 * 与输入无字面关系的历史词“中值”。
 *
 * <p>completion 字段在索引期写入 {@code input / weight / contexts}：
 * 知识点权重 100、资料标题 60，ES 按权重与前缀匹配度排序；定位信息靠返回文本与
 * {@code _source} 里的 title / knowledgePointNames 对齐，前端点一条联想项就能直接落到筛选条件。
 * 不再对 kb_document / knowledge_point 做 {@code LIKE '%kw%'} 查询，避免联想把数据库打满。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SuggestionService {

    /** 内置兜底科目码；实际 context 取值以 {@link #indexedSubjectCodes()} 从索引聚合出来的为准。 */
    private static final List<String> SUBJECT_CODES =
            List.of(SearchConstants.SUBJECT_MATH1, SearchConstants.SUBJECT_CS408);

    private final ElasticsearchSearchClient client;
    private final SearchService searchService;
    private final SearchCorrectionService correctionService;
    private final SearchProperties properties;

    public SuggestionResponse suggest(Long userId, String q, String subjectCode) {
        String keyword = StringUtils.hasText(q) ? q.trim() : "";
        if (keyword.length() > 100) {
            keyword = keyword.substring(0, 100);
        }
        if (keyword.isBlank()) {
            return new SuggestionResponse(List.of());
        }
        int limit = Math.max(1, properties.getMaxSuggestions());
        Map<String, SuggestionResponse.SuggestionItem> deduped = new LinkedHashMap<>();
        List<SuggestionResponse.SuggestionItem> ordered = new ArrayList<>();
        // 科目在入口统一归一（大小写/空白/非法值 → ALL），后续 contexts、纠错与二次校验都复用归一值
        String subject = normalizedSubject(subjectCode);

        String correction = correctionService.correct(keyword, subject);

        // 1. 知识点 / 资料标题：ES completion suggester
        for (SuggestionResponse.SuggestionItem suggestion : esSuggestions(keyword, subject, limit)) {
            if (suggestion.text().equals(keyword) || suggestion.text().equals(correction)) {
                // 与用户输入一模一样或与纠正词重复的条目没有价值
                continue;
            }
            add(ordered, deduped, suggestion);
        }

        // 2. 纠错词作为普通联想项追加；只有它确实包含用户输入时才由 emphasize 标红。
        if (correction != null) {
            add(ordered, deduped, item(SearchConstants.KIND_CORRECTION,
                    correction, keyword, null, null, subject));
        }

        // 3. 兜底拼写纠正：词表纠错没命中、前面也没有联想时才用 ES term suggester
        if (ordered.isEmpty()) {
            String fallback = searchService.spellSuggestion(keyword, SearchConstants.TYPE_ALL);
            if (fallback != null) {
                add(ordered, deduped, item(SearchConstants.KIND_CORRECTION,
                        fallback, keyword, null, null, subject));
            }
        }

        return new SuggestionResponse(ordered.size() > limit ? ordered.subList(0, limit) : ordered);
    }

    /**
     * 一次 completion 查询同时打资料与题目读别名；索引/别名还没建好或 ES 不可用时，
     * 联想降级为空或纠错词，不能因为联想把整个搜索入口打成 503。
     */
    private List<SuggestionResponse.SuggestionItem> esSuggestions(String keyword, String subjectCode,
                                                                  int limit) {
        if (!client.isEnabled()) {
            return List.of();
        }
        try {
            Map<String, Object> completion = new LinkedHashMap<>();
            completion.put("field", "suggest");
            completion.put("size", Math.max(limit * 2, limit));
            completion.put("skip_duplicates", true);
            // completion 定义了 context 后必须带上，否则 ES 报 Missing mandatory contexts；
            // 不筛科目时把索引里实际存在的科目码全部列上，筛科目时只留目标科目（过滤下沉到 ES）。
            List<String> subjects = SearchConstants.SUBJECT_ALL.equals(subjectCode)
                    ? indexedSubjectCodes() : List.of(subjectCode);
            completion.put("contexts", Map.of("subject", subjects));

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("suggest", Map.of("items", Map.of("prefix", keyword,
                    "completion", completion)));
            // completion 不回 _source 时拿不到定位信息；只取用得到的字段，避免把正文整篇拉回来
            body.put("_source", List.of("title", "stem", "docId", "knowledgePointIds",
                    "knowledgePointNames", "subjectCode"));

            JsonNode response = client.search(aliases(), body);
            JsonNode options = response.path("suggest").path("items").path(0).path("options");
            if (!options.isArray()) {
                return List.of();
            }
            List<SuggestionResponse.SuggestionItem> items = new ArrayList<>();
            for (JsonNode option : options) {
                String text = option.path("text").asText("");
                if (text.isBlank()) {
                    continue;
                }
                SuggestionResponse.SuggestionItem suggestion = resolve(option, text, keyword,
                        subjectCode);
                if (suggestion != null) {
                    items.add(suggestion);
                }
                if (items.size() >= limit) {
                    break;
                }
            }
            return items;
        } catch (Exception e) {
            log.warn("ES completion 联想不可用，当前不返回内容联想：{}", e.getMessage());
            return List.of();
        }
    }

    private String aliases() {
        return properties.getMaterialAlias() + "," + properties.getQuestionAlias();
    }

    /**
     * 不筛科目时要列出全部 context：内置两个科目码打底，再从索引聚合出实际写入的 subjectCode。
     * 科目扩展后 context 会出现「专业课」「数据结构」等新取值，只认内置两个会让这些科目的联想恒为空。
     */
    private List<String> indexedSubjectCodes() {
        List<String> codes = new ArrayList<>(SUBJECT_CODES);
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("size", 0);
            body.put("aggs", Map.of("subjects",
                    Map.of("terms", Map.of("field", "subjectCode", "size", 50))));
            JsonNode response = client.search(aliases(), body);
            for (JsonNode bucket : response.path("aggregations").path("subjects").path("buckets")) {
                String code = bucket.path("key").asText("");
                if (!code.isBlank() && !codes.contains(code)) {
                    codes.add(code);
                }
            }
        } catch (Exception e) {
            log.warn("读取索引科目码失败，联想只按内置科目过滤：{}", e.getMessage());
        }
        return codes;
    }

    /** 联想接口不做参数校验，科目大小写/非法值在这里归一，避免 completion contexts 与纠错词表按错科目匹配。 */
    private static String normalizedSubject(String subjectCode) {
        if (subjectCode == null || subjectCode.isBlank()) {
            return SearchConstants.SUBJECT_ALL;
        }
        String value = subjectCode.trim().toUpperCase();
        return SearchConstants.SUBJECTS.contains(value) ? value : SearchConstants.SUBJECT_ALL;
    }

    /**
     * completion 不支持 payload 字段，只回 {@code text}。这里用返回文本与该文档
     * {@code _source} 里的知识点名/标题对齐，还原 kind 与定位 id：
     * 先认完全相等的知识点，再认标题，最后才用前缀兜底（避免“二重积分”吃掉“二重积分的计算”）。
     */
    private static SuggestionResponse.SuggestionItem resolve(JsonNode option, String text,
                                                             String keyword, String subjectCode) {
        JsonNode source = option.path("_source");
        String sourceSubject = source.path("subjectCode").asText("");
        if (!SearchConstants.SUBJECT_ALL.equals(subjectCode)
                && !sourceSubject.isBlank() && !sourceSubject.equals(subjectCode)) {
            // ES 已按 context 过滤，这里再兜一层，防止索引跳过上下文
            return null;
        }
        String subject = sourceSubject.isBlank() ? subjectCode : sourceSubject;
        JsonNode names = source.path("knowledgePointNames");
        JsonNode ids = source.path("knowledgePointIds");

        Long exactKp = null;
        for (int index = 0; index < names.size(); index++) {
            if (text.equals(names.get(index).asText(""))) {
                exactKp = index < ids.size() && ids.get(index).isNumber()
                        ? ids.get(index).asLong() : null;
                break;
            }
        }
        if (exactKp != null || containsName(names, text)) {
            return item(SearchConstants.KIND_KNOWLEDGE_POINT, text, keyword, exactKp, null, subject);
        }

        String title = source.path("title").asText("");
        if (!title.isBlank() && matchesPrefix(title, text)) {
            return item(SearchConstants.KIND_DOCUMENT, text, keyword, null,
                    source.path("docId").isNumber() ? source.path("docId").asLong() : null, subject);
        }

        for (int index = 0; index < names.size(); index++) {
            if (matchesPrefix(names.get(index).asText(""), text)) {
                Long kpId = index < ids.size() && ids.get(index).isNumber()
                        ? ids.get(index).asLong() : null;
                return item(SearchConstants.KIND_KNOWLEDGE_POINT, text, keyword, kpId, null, subject);
            }
        }

        // 题干不进 completion；其余情况按资料标题处理，拿不到 id 也不编造
        if (!source.path("docId").isNumber()) {
            return null;
        }
        return item(SearchConstants.KIND_DOCUMENT, text, keyword, null,
                source.path("docId").asLong(), subject);
    }

    private static boolean containsName(JsonNode names, String text) {
        for (JsonNode name : names) {
            if (text.equals(name.asText(""))) {
                return true;
            }
        }
        return false;
    }

    /** 完全相等，或因为 max_input_length 被截断后互为前缀。 */
    private static boolean matchesPrefix(String candidate, String text) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        return candidate.equals(text) || candidate.startsWith(text) || text.startsWith(candidate);
    }

    private static SuggestionResponse.SuggestionItem item(String kind, String text, String keyword,
                                                          Long knowledgePointId, Long docId,
                                                          String subjectCode) {
        return new SuggestionResponse.SuggestionItem(kind, text,
                emphasize(text, keyword), knowledgePointId, docId, subjectCode);
    }

    /**
     * 服务端补前缀高亮：先按大小写不敏感的前缀匹配，退化为首次出现位置；
     * 文本先做 HTML 转义，只有 {@code <em>} 是服务端自己加的。
     */
    public static String emphasize(String text, String keyword) {
        if (text == null || text.isBlank()) {
            return "";
        }
        if (keyword == null || keyword.isBlank()) {
            return escape(text);
        }
        String lowerText = text.toLowerCase();
        String lowerKeyword = keyword.toLowerCase();
        int index = lowerText.startsWith(lowerKeyword) ? 0 : lowerText.indexOf(lowerKeyword);
        if (index < 0) {
            return escape(text);
        }
        int end = index + keyword.length();
        return escape(text.substring(0, index))
                + "<em>" + escape(text.substring(index, end)) + "</em>"
                + escape(text.substring(end));
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static void add(List<SuggestionResponse.SuggestionItem> ordered,
                            Map<String, SuggestionResponse.SuggestionItem> deduped,
                            SuggestionResponse.SuggestionItem item) {
        if (item.text() == null || item.text().isBlank()) {
            return;
        }
        String key = item.kind() + ":" + item.text();
        if (deduped.putIfAbsent(key, item) == null) {
            ordered.add(item);
        }
    }
}
