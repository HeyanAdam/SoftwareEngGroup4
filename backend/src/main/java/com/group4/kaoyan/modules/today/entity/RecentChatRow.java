package com.group4.kaoyan.modules.today.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 最近一条答疑会话的只读投影（会话 + 最后一条消息）。
 *
 * <p>只读：今日页不创建、不改写会话，会话写入仍由 {@code ChatService} 负责。</p>
 */
@Data
public class RecentChatRow {

    private Long conversationId;
    private String lastMessagePreview;
    private LocalDateTime updatedAt;
}