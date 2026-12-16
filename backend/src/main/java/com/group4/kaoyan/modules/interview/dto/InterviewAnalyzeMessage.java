package com.group4.kaoyan.modules.interview.dto;

import lombok.Data;

import java.io.Serializable;

/**
 * 复试分析任务消息体（Outbox → kaoyan.interview.analyze.queue）。
 *
 * <p>与图片题一致：消息只带定位信息（taskId/sessionId/userId），
 * 消费者按 taskId 回查 sys_async_task 拿完整载荷，避免同一份数据两处各存一份。</p>
 */
@Data
public class InterviewAnalyzeMessage implements Serializable {

    private Long taskId;
    private Long sessionId;
    private Long userId;
}
