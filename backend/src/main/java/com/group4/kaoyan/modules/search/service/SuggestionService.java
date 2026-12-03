package com.group4.kaoyan.modules.search.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.group4.kaoyan.modules.knowledge.entity.KbDocument;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePointAlias;
import com.group4.kaoyan.modules.knowledge.mapper.DocumentMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointAliasMapper;
import com.group4.kaoyan.modules.knowledge.mapper.KnowledgePointMapper;
import com.group4.kaoyan.modules.search.SearchConstants;
import com.group4.kaoyan.modules.search.SearchProperties;
import com.group4.kaoyan.modules.search.dto.SuggestionResponse;
import com.group4.kaoyan.modules.search.entity.SearchHistory;
import com.group4.kaoyan.modules.search.mapper.SearchHistoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 联想排序固定为：最近搜索 → 知识点名称/别名 → 文档标题 → 热门搜索。
 * 同一 kind + 文本只保留第一次出现，避免下拉框重复。
 */
@Service
@RequiredArgsConstructor
public class SuggestionService {

    private final SearchHistoryMapper searchHistoryMapper;
    private final KnowledgePointMapper knowledgePointMapper;
    private final KnowledgePointAliasMapper knowledgePointAliasMapper;
    private final DocumentMapper documentMapper;
    private final SearchService searchService;
    private final SearchProperties properties;

    public SuggestionResponse suggest(Long userId, String q, String subjectCode) {
        String keyword = StringUtils.hasText(q) ? q.trim() : "";
        if (keyword.length() > 100) {
            keyword = keyword.substring(0, 100);
        }
        int limit = Math.max(1, properties.getMaxSuggestions());
        Map<String, SuggestionResponse.SuggestionItem> deduped = new LinkedHashMap<>();
        List<SuggestionResponse.SuggestionItem> ordered = new ArrayList<>();

        // 1. 最近搜索
        for (SearchHistory history : searchHistoryMapper.selectRecent(userId, keyword, limit)) {
            add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                    SearchConstants.KIND_RECENT_SEARCH, history.getKeyword(), null, null, subjectCode));
        }

        // 2. 知识点名称 / 别名
        if (!keyword.isBlank()) {
            for (KnowledgePoint point : knowledgePointMapper.selectList(
                    Wrappers.<KnowledgePoint>lambdaQuery()
                            .eq(KnowledgePoint::getStatus, 1)
                            .like(KnowledgePoint::getName, keyword)
                            .orderByAsc(KnowledgePoint::getSort)
                            .last("LIMIT " + Math.min(limit, 5)))) {
                add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                        SearchConstants.KIND_KNOWLEDGE_POINT, point.getName(),
                        point.getId(), null, subjectCodeOf(point.getSubject())));
            }
            Set<Long> aliasKpIds = new LinkedHashSet<>();
            for (KnowledgePointAlias alias : knowledgePointAliasMapper.selectList(
                    Wrappers.<KnowledgePointAlias>lambdaQuery()
                            .like(KnowledgePointAlias::getAlias, keyword)
                            .last("LIMIT " + Math.min(limit, 5)))) {
                aliasKpIds.add(alias.getKnowledgePointId());
            }
            if (!aliasKpIds.isEmpty()) {
                for (KnowledgePoint point : knowledgePointMapper.selectBatchIds(aliasKpIds)) {
                    add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                            SearchConstants.KIND_KNOWLEDGE_POINT, point.getName(),
                            point.getId(), null, subjectCodeOf(point.getSubject())));
                }
            }
        }

        // 3. 文档标题
        if (!keyword.isBlank()) {
            for (KbDocument doc : documentMapper.selectList(Wrappers.<KbDocument>lambdaQuery()
                    .eq(KbDocument::getPublishStatus, SearchConstants.PUBLISHED)
                    .like(KbDocument::getOriginalFilename, keyword)
                    .orderByDesc(KbDocument::getUpdateTime)
                    .last("LIMIT " + Math.min(limit, 4)))) {
                add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                        SearchConstants.KIND_DOCUMENT, SearchIndexDocumentFactory.documentTitle(doc),
                        null, doc.getId(), subjectCodeOf(doc.getSubject())));
            }
        }

        // 4. 热门搜索
        LocalDateTime since = LocalDateTime.now().minusDays(Math.max(1, properties.getHotSearchDays()));
        for (SearchHistory history : searchHistoryMapper.selectHot(since, subjectCode, limit)) {
            add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                    SearchConstants.KIND_HOT_SEARCH, history.getKeyword(), null, null, subjectCode));
        }

        // 5. 拼写纠正：只在前面都没有联想时补一条，避免正确关键词被“纠正”
        if (ordered.isEmpty() && !keyword.isBlank()) {
            String correction = searchService.spellSuggestion(keyword, SearchConstants.TYPE_ALL);
            if (correction != null) {
                add(ordered, deduped, new SuggestionResponse.SuggestionItem(
                        SearchConstants.KIND_CORRECTION, correction, null, null, subjectCode));
            }
        }

        return new SuggestionResponse(ordered.size() > limit ? ordered.subList(0, limit) : ordered);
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

    private static String subjectCodeOf(String subject) {
        if (subject == null) {
            return null;
        }
        return "数学一".equals(subject) ? SearchConstants.SUBJECT_MATH1 : subject;
    }
}
