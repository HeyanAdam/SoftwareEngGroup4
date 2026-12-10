package com.group4.kaoyan.modules.imagequestion.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 图片识别任务消息体（Outbox → kaoyan.image.question.queue）。
 *
 * <p>消费者按 {@code taskId} 回查任务表拿完整载荷，消息本身只带定位信息，
 * 避免同一条数据在两处各存一份、改一处忘一处。</p>
 */
@Data
public class ImageQuestionTaskMessage implements Serializable {

    private Long taskId;
    private Long userId;
    private Long fileId;
    private String extraQuestion;
}