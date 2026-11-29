package com.group4.kaoyan.modules.learning.constant;

/**
 * 困惑类型（成员 D 契约 §7.2）。由确定性关键词规则判定，不调用 LLM。
 */
public enum ConfusionType {
    CONCEPT_MISSING,
    CONDITION_CONFUSED,
    METHOD_UNKNOWN,
    CALCULATION_ERROR,
    ANALYSIS_ERROR,
    FOLLOW_UP,
    UNKNOWN
}
