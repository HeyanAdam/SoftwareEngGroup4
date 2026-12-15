package com.group4.kaoyan.modules.search.dto;

import java.util.List;

public record SearchResponse(
        List<SearchItem> items,
        String nextCursor,
        boolean hasMore,
        String suggestion,
        String effectiveQuery,
        boolean autoCorrected) {

    public record SearchItem(
            String id,
            String resultType,
            String title,
            String titleHighlight,
            String snippet,
            String subjectCode,
            String subjectName,
            Long docId,
            Long chunkId,
            Integer pageNo,
            List<String> knowledgePointNames,
            Double score,
            String updatedAt,
            Long questionId,
            String difficulty,
            List<Long> knowledgePointIds,
            List<String> knowledgePointHighlights) {
    }
}
