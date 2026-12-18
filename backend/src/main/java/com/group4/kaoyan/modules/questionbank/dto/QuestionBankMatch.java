package com.group4.kaoyan.modules.questionbank.dto;

import java.util.List;
import java.util.Map;

/**
 * 一次题库命中的结果快照。
 *
 * <p>只包含<b>人工核验过</b>的题干、答案与解析（题目必须是
 * {@code review_status = APPROVED} 且 {@code publish_status = PUBLISHED}）。
 * 没有命中时调用方拿不到本对象，由调用方回落到大模型。</p>
 *
 * @param questionId      题库主键
 * @param questionCode    业务题号，例如 {@code Q_408_OS_032}
 * @param subject         科目代码，例如 {@code CS408}
 * @param type            题型，SINGLE_CHOICE / CALCULATION …
 * @param difficulty      难度
 * @param stem            题干
 * @param options         选项，非选择题为空 Map
 * @param answer          答案
 * @param explanation     解析
 * @param sourceName      来源说明，例如「2024 年 408 统考真题·第 12 题」
 * @param knowledgePointIds   关联知识点主键，用于学习画像
 * @param knowledgePointCodes 关联知识点编码，例如 {@code KP_408_OS_005}
 * @param score           相似度得分（0–1），1.0 表示归一化后完全一致
 */
public record QuestionBankMatch(
        Long questionId,
        String questionCode,
        String subject,
        String type,
        String difficulty,
        String stem,
        Map<String, String> options,
        String answer,
        String explanation,
        String sourceName,
        List<Long> knowledgePointIds,
        List<String> knowledgePointCodes,
        double score) {

    /** 是否精确命中（归一化后题干完全一致）。 */
    public boolean exact() {
        return score >= 0.999;
    }
}
