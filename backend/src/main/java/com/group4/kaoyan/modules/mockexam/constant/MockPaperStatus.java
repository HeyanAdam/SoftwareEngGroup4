package com.group4.kaoyan.modules.mockexam.constant;

/**
 * 模考试卷状态（V48 mock_paper.status）。
 *
 * <p>状态转换只能由 Service 执行，Controller 不接受前端传状态。</p>
 */
public enum MockPaperStatus {
    CREATED,
    ANSWERING,
    SUBMITTED,
    SCORED
}