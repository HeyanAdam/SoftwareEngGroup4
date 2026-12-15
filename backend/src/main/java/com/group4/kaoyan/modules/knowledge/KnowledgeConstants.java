package com.group4.kaoyan.modules.knowledge;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * 知识库业务枚举（契约第 9 章）。
 *
 * <p>枚举值一律大写字符串，和数据库、接口、前端展示共用同一套字面量，
 * 不允许各处自己拼字符串，避免"前端按 DRAFT 判断、后端写 Draft"这种低级错。</p>
 */
public final class KnowledgeConstants {

    private KnowledgeConstants() {
    }

    /** 数一科目名，与知识点 subject 字段取值一致 */
    public static final String SUBJECT_MATH1 = "数学一";

    /**
     * 系统支持的科目：建库、知识点、文档上传/改元数据共用同一套字面量。
     * 数学一保留为规范值（既有知识库、知识点、文档与科目识别都在用它），前端「数学」选项提交的就是它。
     */
    public static final Set<String> SUBJECTS = Set.of(
            SUBJECT_MATH1, "计算机网络", "计算机操作系统", "计算机组成原理", "数据结构");

    // ---------- 文档处理状态（9.1） ----------

    public static final String DOC_UPLOADED = "UPLOADED";
    public static final String DOC_PARSING = "PARSING";
    public static final String DOC_SPLITTING = "SPLITTING";
    public static final String DOC_EMBEDDING = "EMBEDDING";
    public static final String DOC_READY = "READY";
    public static final String DOC_FAILED = "FAILED";

    // ---------- 发布状态（9.2） ----------

    public static final String PUBLISH_DRAFT = "DRAFT";
    public static final String PUBLISH_PUBLISHED = "PUBLISHED";
    public static final String PUBLISH_ARCHIVED = "ARCHIVED";

    public static final Set<String> PUBLISH_STATUSES =
            Set.of(PUBLISH_DRAFT, PUBLISH_PUBLISHED, PUBLISH_ARCHIVED);

    // ---------- 文档类型（9.3） ----------

    public static final Set<String> DOC_TYPES = Set.of(
            "SYLLABUS", "TEXTBOOK", "LECTURE", "KNOWLEDGE_CARD", "PAST_EXAM", "OTHER");

    // ---------- 权威级别（9.4） ----------

    public static final Set<String> AUTHORITIES = Set.of(
            "OFFICIAL", "UNIVERSITY", "TEAM_REVIEWED", "PERSONAL");

    // ---------- 题目类型（9.5） ----------

    public static final Set<String> QUESTION_TYPES = Set.of(
            "SINGLE_CHOICE", "MULTIPLE_CHOICE", "TRUE_FALSE",
            "SHORT_ANSWER", "CALCULATION", "PROOF");

    // ---------- 难度（9.6） ----------

    public static final Set<String> DIFFICULTIES = Set.of("EASY", "MEDIUM", "HARD");

    // ---------- 审题状态（9.7） ----------

    public static final String REVIEW_DRAFT = "DRAFT";
    public static final String REVIEW_PENDING = "PENDING_REVIEW";
    public static final String REVIEW_APPROVED = "APPROVED";
    public static final String REVIEW_REJECTED = "REJECTED";

    public static final Set<String> REVIEW_STATUSES =
            Set.of(REVIEW_DRAFT, REVIEW_PENDING, REVIEW_APPROVED, REVIEW_REJECTED);

    // ---------- 关系类型 ----------

    public static final String RELATION_PRIMARY = "PRIMARY";
    public static final String RELATION_PREREQUISITE = "PREREQUISITE";
    public static final String RELATION_RELATED = "RELATED";

    public static final Set<String> RELATION_TYPES = Set.of("PRIMARY", "PREREQUISITE", "RELATED");

    // ---------- 切片内容类型 ----------

    public static final Set<String> CONTENT_TYPES = Set.of(
            "DEFINITION", "THEOREM", "EXAMPLE", "EXERCISE", "OTHER", "PARAGRAPH");

    // ---------- 知识点 ID 格式（契约 6.1） ----------

    /** 数学一只允许 CALC（高数）/ LINALG（线代）/ PROB（概率论）三个模块 */
    public static final Pattern KP_CODE_PATTERN =
            Pattern.compile("^KP_MATH1_(CALC|LINALG|PROB)_\\d{3}$");

    /** 其它科目：KP_<科目>_<模块…>_<3位>，数学一仍走上面的严格规则 */
    public static final Pattern KP_CODE_GENERIC_PATTERN =
            Pattern.compile("^KP_[A-Z0-9]+(?:_[A-Z0-9]+)*_\\d{3}$");

    public static boolean isValidKpCode(String code) {
        if (code == null) {
            return false;
        }
        return code.startsWith("KP_MATH1_")
                ? KP_CODE_PATTERN.matcher(code).matches()
                : KP_CODE_GENERIC_PATTERN.matcher(code).matches();
    }

    /** 判断是否为合法发布状态，非法值直接拒绝，避免脏数据进库 */
    public static boolean isValidPublishStatus(String value) {
        return value != null && PUBLISH_STATUSES.contains(value);
    }
}
