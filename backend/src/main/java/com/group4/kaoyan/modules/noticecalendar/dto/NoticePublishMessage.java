package com.group4.kaoyan.modules.noticecalendar.dto;

/**
 * 通知发布广播消息（RabbitMQ payload）。
 *
 * <p>消息只带 id 与展示需要的字段，消费端按 {@code noticeId} 回查数据库，
 * 保证「消息内容」和「库里正文」不会长期不一致。</p>
 */
public record NoticePublishMessage(
        Long noticeId,
        String title,
        String category,
        String summary) {
}
