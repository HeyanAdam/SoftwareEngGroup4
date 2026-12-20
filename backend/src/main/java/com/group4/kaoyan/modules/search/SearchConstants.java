// [精读] 所属任务：全文检索（后端常量表）。
// [精读] 分组：结果类型 ALL/LECTURE/KNOWLEDGE_CARD/QUESTION；科目 ALL/MATH1/CS408；排序 relevance/updatedAt/difficulty；联想 kind 只有 KNOWLEDGE_POINT/DOCUMENT/CORRECTION 三种（后端实际会产出的）；分页默认 20、上限 50；索引状态 PUBLISHED/APPROVED；MQ 事件类型 SEARCH_MATERIAL_UPSERT/DELETE、SEARCH_QUESTION_UPSERT/DELETE、SEARCH_REINDEX_REQUESTED；重建目标 ALL/MATERIAL/QUESTION。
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

    /** 408 统考及其子科目、历史导入数据里的“专业课”统一归并到 CS408。 */
    private static final Set<String> CS408_ALIASES = Set.of(
            SUBJECT_CS408, "408", "计算机408", "计算机 408",
            "计算机学科专业基础", "计算机学科专业基础综合", "专业课",
            "计算机网络", "计算机操作系统", "计算机组成原理", "数据结构");

    /**
     * 把知识库/题目表里的 subject 取值归一成搜索契约编码：
     * 数学一/数一/MATH1 → MATH1；408 及其子科目、专业课 → CS408；无法识别的值原样返回。
     */
    public static String toSubjectCode(String subject) {
        if (subject == null) {
            return "";
        }
        String value = subject.trim();
        if (value.isEmpty()) {
            return "";
        }
        if ("数学一".equals(value) || "数一".equals(value) || SUBJECT_MATH1.equalsIgnoreCase(value)) {
            return SUBJECT_MATH1;
        }
        for (String alias : CS408_ALIASES) {
            if (alias.equalsIgnoreCase(value)) {
                return SUBJECT_CS408;
            }
        }
        return value;
    }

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
