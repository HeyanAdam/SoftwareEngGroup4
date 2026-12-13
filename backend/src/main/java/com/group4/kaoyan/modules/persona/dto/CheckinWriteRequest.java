package com.group4.kaoyan.modules.persona.dto;

/**
 * 今日打卡入参。契约 §4.5。
 *
 * <p>studyMinutes 为空时由服务端取今日已完成任务的预计分钟数；
 * mood 为空按 NORMAL 处理；note 最长 200 字。</p>
 */
public record CheckinWriteRequest(
        Integer studyMinutes,
        String mood,
        String note) {
}