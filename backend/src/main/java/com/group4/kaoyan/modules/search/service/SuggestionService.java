package com.group4.kaoyan.modules.search.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.client.ElasticsearchSearchClient;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.entity.SearchHistory;
import com.group4.kaoyan.modules.search.mapper.SearchHistoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 搜索联想：错字纠正（受控词表，见 {@link SearchCorrectionService}）排第一，
 * 内容类联想（知识点、资料标题）走 Elasticsearch completion suggester，
 * 行为类联想（最近搜索、热门搜索）与兜底拼写纠正保持原有实现。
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

    /** 与索引里写入的 subject context 取值一致；新增科目时同步这里和 SearchConstants。 */
    private static final List<String> SUBJECT_CODES =
            List.of(SearchConstants.SUBJECT_MATH1, SearchConstants.SUBJECT_CS408);

    private final SearchHistoryMapper searchHistoryMapper;
    private final ElasticsearchSearchClient client;
    private final SearchService searchService;
    private final SearchCorrectionService correctionService;
    private final SearchProperties properties;

    public SuggestionResponse suggest(Long userId, String q, String subjectCode) {
        String keyword = StringUtils.hasText(q) ? q.trim() : "";
        if (keyword.length() > 100) {
            keyword = keyword.substring(0, 100);
        }
        int limit = Math.max(1, properties.getMaxSuggestions());
        Map<String, SuggestionResponse.SuggestionItem> deduped = new LinkedHashMap<>();
        List<SuggestionResponse.SuggestionItem> ordered = new ArrayList<>();

        // 0. 错字纠正排第一：用户敲错字时下拉里第一位就是“他想搜的词”，
        // 不能等到“前面都没有联想”才补，否则会被索引里的错字词条或热门搜索挤掉。
        String correction = keyword.isBlank() ? null
                : correctionService.correct(keyword, normalizedSubject(subjectCode));
        if (correction != null) {
            add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                    SearchConstants.KIND_CORRECTION, correction, highlightDiff(correction, keyword),
                    null, null, subjectCode));
        }

        // 1. 最近搜索（用户行为数据，留在 MySQL，量级只有几条）
        for (SearchHistory history : searchHistoryMapper.selectRecent(userId, keyword, limit)) {
            add(ordered, deduped, item(SearchConstants.KIND_RECENT_SEARCH,
                    history.getKeyword(), keyword, null, null, subjectCode));
        }

        // 2. 知识点 / 资料标题：ES completion suggester
        if (!keyword.isBlank()) {
            for (SuggestionResponse.SuggestionItem suggestion : esSuggestions(keyword, subjectCode, limit)) {
                if (suggestion.text().equals(keyword) || suggestion.text().equals(correction)) {
                    // 与用户输入一模一样（索引里就是把错字写进去了）或与纠正词重复的条目没有价值
                    continue;
                }
                add(ordered, deduped, suggestion);
            }
        }

        // 3. 热门搜索
        LocalDateTime since = LocalDateTime.now().minusDays(Math.max(1, properties.getHotSearchDays()));
        for (SearchHistory history : searchHistoryMapper.selectHot(since, subjectCode, limit)) {
            add(ordered, deduped, item(SearchConstants.KIND_HOT_SEARCH,
                    history.getKeyword(), keyword, null, null, subjectCode));
        }

        // 4. 兜底拼写纠正：词表纠错没命中、前面也没有联想时才用 ES term suggester
        if (ordered.isEmpty() && !keyword.isBlank()) {
            String fallback = searchService.spellSuggestion(keyword, SearchConstants.TYPE_ALL);
            if (fallback != null) {
                add(ordered, deduped, item(SearchConstants.KIND_CORRECTION,
                        fallback, keyword, null, null, subjectCode));
            }
        }

        return new SuggestionResponse(ordered.size() > limit ? ordered.subList(0, limit) : ordered);
    }

    /**
     * 一次 completion 查询同时打资料与题目读别名；索引/别名还没建好或 ES 不可用时，
     * 联想降级为最近搜索 + 热门搜索，不能因为联想把整个搜索入口打成 503。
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
            // 不筛科目时把已知科目全部列上，筛科目时只留目标科目（过滤下沉到 ES）。
            List<String> subjects = SearchConstants.SUBJECT_ALL.equals(subjectCode)
                    ? SUBJECT_CODES : List.of(subjectCode);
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
            log.warn("ES completion 联想不可用，降级为最近/热门搜索：{}", e.getMessage());
            return List.of();
        }
    }

    private String aliases() {
        return properties.getMaterialAlias() + "," + properties.getQuestionAlias();
    }

    /** 联想接口不做参数校验，科目大小写/非法值在这里归一，避免纠错词表按错科目加载。 */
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

    /**
     * 纠错项高亮：只标出被纠正的那一段（“中<em>值</em>定理”），
     * 让用户一眼看到系统改了什么，而不是把整条建议都涂色。
     */
    public static String highlightDiff(String text, String keyword) {
        if (text == null || text.isBlank()) {
            return "";
        }
        if (keyword == null || keyword.isBlank() || text.equals(keyword)) {
            return escape(text);
        }
        int prefix = 0;
        int maxPrefix = Math.min(text.length(), keyword.length());
        while (prefix < maxPrefix && text.charAt(prefix) == keyword.charAt(prefix)) {
            prefix++;
        }
        int suffix = 0;
        int maxSuffix = Math.min(text.length() - prefix, keyword.length() - prefix);
        while (suffix < maxSuffix
                && text.charAt(text.length() - 1 - suffix) == keyword.charAt(keyword.length() - 1 - suffix)) {
            suffix++;
        }
        if (prefix + suffix >= text.length()) {
            return escape(text);
        }
        int end = text.length() - suffix;
        return escape(text.substring(0, prefix))
                + "<em>" + escape(text.substring(prefix, end)) + "</em>"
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