package com.group4.kaoyan.modules.search.dto;

import jakarta.validation.constraints.Pattern;

/** target=ALL/MATERIAL/QUESTION；docId/questionId/kbId 三者用于局部重建。 */
public record ReindexRequest(
        @Pattern(regexp = "ALL|MATERIAL|QUESTION", message = "重建目标只能是 ALL / MATERIAL / QUESTION")
        String target,
        Long docId,
        Long questionId,
        Long kbId) {
}
