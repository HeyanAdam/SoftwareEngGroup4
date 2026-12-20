// [精读] 所属任务：全文检索（重建请求 DTO）。
// [精读] 用法：target 只在全量/按类型重建时用（ALL/MATERIAL/QUESTION，默认 ALL）；docId/questionId/kbId 任一有值时走局部重建（只重建该文档/题目/知识库，不切索引）。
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
