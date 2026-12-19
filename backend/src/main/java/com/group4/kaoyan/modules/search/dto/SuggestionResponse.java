// [精读] 所属任务：全文检索（联想响应 DTO）。
// [精读] 字段：kind 为 KNOWLEDGE_POINT/DOCUMENT/CORRECTION；highlight 是服务端加好 <em> 的展示文本（ES completion 只回原词，前缀高亮由 SuggestionService 补）；knowledgePointId/docId 供前端点选后直接落筛选条件。
package com.group4.kaoyan.modules.search.dto;

import java.util.List;

public record SuggestionResponse(List<SuggestionItem> items) {

    /**
     * 联想条目。
     *
     * <p>{@code highlight} 是服务端加好 {@code <em>} 的展示文本：ES completion 只回原始词条，
     * 前缀强调必须由服务端补，否则前端拿不到“用户输入的那一段”。</p>
     */
    public record SuggestionItem(
            String kind,
            String text,
            String highlight,
            Long knowledgePointId,
            Long docId,
            String subjectCode) {
    }
}
