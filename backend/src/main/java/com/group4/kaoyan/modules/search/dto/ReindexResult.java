// [精读] 所属任务：全文检索（重建结果 DTO）。
// [精读] 字段含义：target 是实际重建对象（DOCUMENT/QUESTION/KB/ALL/MATERIAL/QUESTION）；indexName 是写入的别名；indexedCount 是写入文档数；durationMs 耗时；readAlias 提示切换后的读别名。
package com.group4.kaoyan.modules.search.dto;

public record ReindexResult(
        String target,
        String indexName,
        long indexedCount,
        long durationMs,
        String readAlias) {
}
