// [精读] 所属任务：全文检索（搜索响应 DTO）。
// [精读] 外层字段：items 当前页结果；nextCursor 下一页游标（hasMore=false 时为 null）；suggestion/effectiveQuery/autoCorrected 描述纠错是否生效；SearchItem 中 resultType 区分资料/知识卡/题目，资料带 docId/chunkId/pageNo，题目带 questionId/difficulty 且不含答案。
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
