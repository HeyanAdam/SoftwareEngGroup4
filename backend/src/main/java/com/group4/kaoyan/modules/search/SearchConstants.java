package com.group4.kaoyan.modules.search;

import java.util.Set;

/** 搜索契约常量：类型、科目、联想 kind、事件类型都集中在这里，避免字符串散落。 */
public final class SearchConstants {

    private SearchConstants() {
    }

    public static final String TYPE_ALL = "ALL";
    public static final String TYPE_LECTURE = "LECTURE";
    public static final String TYPE_KNOWLEDGE_CARD = "KNOWLEDGE_CARD";
    public static final String TYPE_QUESTION = "QUESTION";
    public static final Set<String> TYPES = Set.of(TYPE_ALL, TYPE_LECTURE, TYPE_KNOWLEDGE_CARD, TYPE_QUESTION);

    public static final String SUBJECT_ALL = "ALL";
    public static final String SUBJECT_MATH1 = "MATH1";
    public static final String SUBJECT_CS408 = "CS408";
    public static final Set<String> SUBJECTS = Set.of(SUBJECT_ALL, SUBJECT_MATH1, SUBJECT_CS408);

    public static final String SORT_RELEVANCE = "relevance";
    public static final String SORT_UPDATED_AT = "updatedAt";
    public static final String SORT_DIFFICULTY = "difficulty";

    public static final String RESULT_LECTURE = "LECTURE";
    public static final String RESULT_KNOWLEDGE_CARD = "KNOWLEDGE_CARD";
    public static final String RESULT_QUESTION = "QUESTION";

    /** 院校文档与资料文档共用 material 索引与 docId 字段，靠 docType 区分。 */
    public static final String DOC_TYPE_SCHOOL = "SCHOOL";

    public static final String KIND_KNOWLEDGE_POINT = "KNOWLEDGE_POINT";
    public static final String KIND_DOCUMENT = "DOCUMENT";
    public static final String KIND_RECENT_SEARCH = "RECENT_SEARCH";
    public static final String KIND_HOT_SEARCH = "HOT_SEARCH";
    public static final String KIND_CORRECTION = "CORRECTION";

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 50;

    public static final String PUBLISHED = "PUBLISHED";
    public static final String APPROVED = "APPROVED";

    public static final String EVENT_MATERIAL_UPSERT = "SEARCH_MATERIAL_UPSERT";
    public static final String EVENT_MATERIAL_DELETE = "SEARCH_MATERIAL_DELETE";
    public static final String EVENT_QUESTION_UPSERT = "SEARCH_QUESTION_UPSERT";
    public static final String EVENT_QUESTION_DELETE = "SEARCH_QUESTION_DELETE";
    public static final String EVENT_REINDEX_REQUESTED = "SEARCH_REINDEX_REQUESTED";

    public static final String REINDEX_ALL = "ALL";
    public static final String REINDEX_MATERIAL = "MATERIAL";
    public static final String REINDEX_QUESTION = "QUESTION";
}
