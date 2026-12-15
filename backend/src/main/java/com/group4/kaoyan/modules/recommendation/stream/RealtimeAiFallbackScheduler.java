package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeAiFallbackScheduler {

    private final RealtimeAiFallbackWorker worker;
    private final RealtimeAiCoordinator coordinator;

    @Value("${kaoyan.realtime-recommendation.ai-fallback-enabled:true}")
    private boolean enabled;

    public boolean schedule(Long userId, KnowledgePoint point,
                            RealtimeProfileView profile, Long lastMessageId) {
        if (!enabled || userId == null || point == null || point.getId() == null) {
            return false;
        }
        if (!coordinator.tryStart(userId, point.getId())) {
            return false;
        }
        try {
            worker.generateAsync(userId, point, profile, lastMessageId);
            return true;
        } catch (RuntimeException e) {
            coordinator.finish(userId, point.getId());
            log.warn("AI兜底出题任务提交失败 userId={} kpId={} err={}",
                    userId, point.getId(), e.getMessage());
            return false;
        }
    }
}
