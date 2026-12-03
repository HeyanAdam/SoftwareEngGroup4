package com.group4.kaoyan.modules.search.service;

import com.group4.kaoyan.modules.search.entity.SearchHistory;
import com.group4.kaoyan.modules.search.mapper.SearchHistoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/** 搜索历史落库：联想接口的“最近搜索/热门搜索”依赖它，写失败不能影响搜索结果。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SearchHistoryService {

    private final SearchHistoryMapper searchHistoryMapper;

    public void recordSafely(Long userId, String keyword, String subjectCode, int resultCount) {
        if (userId == null || keyword == null || keyword.isBlank()) {
            return;
        }
        try {
            SearchHistory history = new SearchHistory();
            history.setUserId(userId);
            history.setKeyword(keyword.length() > 100 ? keyword.substring(0, 100) : keyword);
            history.setSubjectCode(subjectCode);
            history.setResultCount(resultCount);
            history.setCreatedAt(LocalDateTime.now());
            searchHistoryMapper.insert(history);
        } catch (Exception e) {
            log.warn("搜索历史写入失败，忽略 keyword={}：{}", keyword, e.getMessage());
        }
    }
}
