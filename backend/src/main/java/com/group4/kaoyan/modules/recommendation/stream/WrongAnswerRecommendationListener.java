package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.learning.event.WrongAnswerRecordedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 答错后的即时推荐入口。
 *
 * <p>Kafka/Flink 仍是学习画像的主链路；这里负责在答题事务提交后立刻基于刚产生的
 * 错题生成一批变式题，避免用户必须等待流作业处理或主动进入答疑页才能看到结果。
 * 两条链路共用 Redis 节流键和推荐去重键，重复触发不会重复生成同一道题。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kaoyan.realtime-recommendation.enabled",
        havingValue = "true",
        matchIfMissing = false)
public class WrongAnswerRecommendationListener {

    private static final org.slf4j.Logger RECOMMENDATION =
            LoggerFactory.getLogger("recommendation");

    private final RealtimeRecommendationService recommendationService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onWrongAnswerCommitted(WrongAnswerRecordedEvent event) {
        long started = System.currentTimeMillis();
        try {
            int count = recommendationService.recommendFromWrong(event);
            RECOMMENDATION.info("wrong_answer recommendation userId={} kpId={} attemptId={} "
                            + "recommendationCount={} latencyMs={}",
                    event.userId(), event.knowledgePointId(), event.attemptId(), count,
                    System.currentTimeMillis() - started);
        } catch (Exception e) {
            // 推荐是答题后的增强能力，失败不能反向影响已经提交的答题结果。
            log.warn("答错即时推荐失败 userId={} kpId={} attemptId={} err={}",
                    event.userId(), event.knowledgePointId(), event.attemptId(), e.getMessage());
        }
    }
}
