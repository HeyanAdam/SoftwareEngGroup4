package com.group4.kaoyan.modules.learning.service;

import com.group4.kaoyan.modules.learning.entity.StreamEventOutbox;
import com.group4.kaoyan.modules.learning.mapper.StreamEventOutboxMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 每 500ms 发布一批 Outbox。失败事件保留并按指数退避重试。
 *
 * <p>离线开发（无 Kafka）时必须关掉：Kafka 的 send().get() 会在元数据缺失时
 * 阻塞到 max.block.ms（60 秒），而 Spring 默认调度线程只有 1 个，
 * 会把同一线程上的 {@code OutboxPublisherJob}（图片识别任务投递）一起拖慢，
 * 表现为「识别超时」。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "kaoyan.realtime-recommendation.enabled", havingValue = "true",
        matchIfMissing = true)
public class StreamEventOutboxJob {

    private static final org.slf4j.Logger RECOMMENDATION =
            LoggerFactory.getLogger("recommendation");
    private static final int STUCK_MINUTES = 5;

    private final StreamEventOutboxMapper outboxMapper;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final Clock studyClock;

    @Value("${kaoyan.realtime-recommendation.outbox.batch-size:50}")
    private int batchSize;

    @Value("${kaoyan.realtime-recommendation.outbox.send-timeout-seconds:5}")
    private long sendTimeoutSeconds;

    @Value("${kaoyan.realtime-recommendation.outbox.max-retries:20}")
    private int maxRetries;

    @Scheduled(fixedDelayString = "${kaoyan.realtime-recommendation.outbox.poll-delay-ms:500}")
    @SchedulerLock(name = "kafka-stream-event-outbox", lockAtMostFor = "PT2M")
    public void publishBatch() {
        LocalDateTime now = LocalDateTime.now(studyClock);
        outboxMapper.resetStuck(now.minusMinutes(STUCK_MINUTES), now);
        List<StreamEventOutbox> due = outboxMapper.selectDue(now, Math.max(1, batchSize));
        for (StreamEventOutbox row : due) {
            if (outboxMapper.claim(row.getId(), now) == 0) {
                // 另一个实例已抢走，或该行在查询后被处理
                continue;
            }
            try {
                kafkaTemplate.send(row.getTopic(), row.getPartitionKey(), row.getPayloadJson())
                        .get(sendTimeoutSeconds, TimeUnit.SECONDS);
                outboxMapper.markPublished(row.getId(), LocalDateTime.now(studyClock));
                RECOMMENDATION.info("stream_outbox published eventId={} topic={} userId={}",
                        row.getEventId(), row.getTopic(), row.getPartitionKey());
            } catch (Exception e) {
                int attempts = (row.getRetryCount() == null ? 0 : row.getRetryCount()) + 1;
                boolean failed = attempts >= maxRetries;
                long delaySeconds = Math.min(300, 1L << Math.min(8, attempts - 1));
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                outboxMapper.markFailedAttempt(row.getId(),
                        failed ? "FAILED" : "RETRY_WAIT",
                        attempts,
                        LocalDateTime.now(studyClock).plusSeconds(delaySeconds),
                        message.length() > 1000 ? message.substring(0, 1000) : message,
                        LocalDateTime.now(studyClock));
                RECOMMENDATION.warn("stream_outbox publish failed eventId={} attempt={} final={} err={}",
                        row.getEventId(), attempts, failed, message);
            }
        }
    }
}
