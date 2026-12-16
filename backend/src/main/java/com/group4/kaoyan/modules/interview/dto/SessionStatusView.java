package com.group4.kaoyan.modules.interview.dto;

/**
 * 状态类响应（契约冻结）：绑定媒体返回 {@code {sessionId, status:"UPLOADED"}}，
 * 发起分析返回 {@code {sessionId, status:"ANALYZING"}}（重复发起幂等返回当前状态）。
 */
public record SessionStatusView(Long sessionId, String status) {
}
