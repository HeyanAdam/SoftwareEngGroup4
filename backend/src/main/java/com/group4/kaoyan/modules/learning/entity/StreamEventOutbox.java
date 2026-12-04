package com.group4.kaoyan.modules.learning.entity;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class StreamEventOutbox {

    private Long id;
    private String eventId;
    private String topic;
    private String partitionKey;
    private String messageType;
    private String payloadJson;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryAt;
    private String lastError;
    private LocalDateTime publishedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
