package com.group4.kaoyan.modules.mockexam.constant;

import java.math.BigDecimal;

/**
 * 模考模块固定口径。
 */
public final class MockExamConstants {

    /** 写入 question_attempt.source 的来源标识。 */
    public static final String SOURCE_MOCK = "MOCK";

    public static final int MIN_QUESTION_COUNT = 5;
    public static final int MAX_QUESTION_COUNT = 10;

    /** 试卷满分，与契约 V1.1 一致。 */
    public static final BigDecimal TOTAL_SCORE = new BigDecimal("100.00");

    /** 列表默认页大小。 */
    public static final int DEFAULT_PAGE_SIZE = 20;

    private MockExamConstants() {
    }
}