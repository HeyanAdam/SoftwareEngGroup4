package com.group4.kaoyan.modules.search.dto;

public record ReindexResult(
        String target,
        String indexName,
        long indexedCount,
        long durationMs,
        String readAlias) {
}
