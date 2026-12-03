package com.group4.kaoyan.modules.search.dto;

/** target=ALL/MATERIAL/QUESTION；docId/questionId/kbId 三者用于局部重建。 */
public record ReindexRequest(String target, Long docId, Long questionId, Long kbId) {
}
