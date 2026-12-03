package com.group4.kaoyan.modules.search.dto;

import java.util.List;

public record SuggestionResponse(List<SuggestionItem> items) {

    public record SuggestionItem(
            String kind,
            String text,
            Long knowledgePointId,
            Long docId,
            String subjectCode) {
    }
}
