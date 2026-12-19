// [精读] 所属任务：全文检索（索引同步 MQ 消息体）。
// [精读] 字段：eventType 取 SearchConstants 的 5 种事件；docId/questionId/target/kbId 按事件类型取用（upsert/delete 用 docId 或 questionId，reindex 用 target+kbId）。
package com.group4.kaoyan.modules.search.sync;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.group4.kaoyan.modules.search.SearchConstants;

/** Outbox 消息体：消费者只依赖 eventType + 对应 id。 */
public record SearchSyncEvent(
        @JsonProperty("eventType") String eventType,
        @JsonProperty("docId") Long docId,
        @JsonProperty("questionId") Long questionId,
        @JsonProperty("target") String target,
        @JsonProperty("kbId") Long kbId) {

    @JsonCreator
    public SearchSyncEvent {
    }

    public static SearchSyncEvent materialUpsert(Long docId) {
        return new SearchSyncEvent(SearchConstants.EVENT_MATERIAL_UPSERT, docId, null, null, null);
    }

    public static SearchSyncEvent materialDelete(Long docId) {
        return new SearchSyncEvent(SearchConstants.EVENT_MATERIAL_DELETE, docId, null, null, null);
    }

    public static SearchSyncEvent questionUpsert(Long questionId) {
        return new SearchSyncEvent(SearchConstants.EVENT_QUESTION_UPSERT, null, questionId, null, null);
    }

    public static SearchSyncEvent questionDelete(Long questionId) {
        return new SearchSyncEvent(SearchConstants.EVENT_QUESTION_DELETE, null, questionId, null, null);
    }

    public static SearchSyncEvent reindex(String target, Long kbId) {
        return new SearchSyncEvent(SearchConstants.EVENT_REINDEX_REQUESTED, null, null, target, kbId);
    }
}
