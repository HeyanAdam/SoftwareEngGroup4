package com.group4.kaoyan.modules.recommendation.stream;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 控制 AI 兜底出题的并发、冷却和页面可见的“生成中”状态。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeAiCoordinator {

    private static final Duration GENERATING_TTL = Duration.ofMinutes(3);
    private static final Duration COOLDOWN_TTL = Duration.ofMinutes(30);

    private final StringRedisTemplate redisTemplate;
    private final Set<String> localGenerating = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Long> localCooldownUntil = new ConcurrentHashMap<>();

    public boolean tryStart(Long userId, Long knowledgePointId) {
        String key = key(userId, knowledgePointId);
        long now = System.currentTimeMillis();
        AtomicBoolean allowed = new AtomicBoolean(false);
        localCooldownUntil.compute(key, (ignored, until) -> {
            if (until != null && until > now) {
                return until;
            }
            allowed.set(true);
            return now + COOLDOWN_TTL.toMillis();
        });
        if (!allowed.get()) {
            return false;
        }
        if (!localGenerating.add(key)) {
            return false;
        }
        try {
            Boolean acquired = redisTemplate.opsForValue().setIfAbsent(
                    generatingKey(userId, knowledgePointId), "1", GENERATING_TTL);
            if (!Boolean.TRUE.equals(acquired)) {
                localGenerating.remove(key);
                return false;
            }
        } catch (Exception e) {
            // Redis 异常不阻断本机单进程防重；冷却仍在本地生效。
            log.warn("AI兜底生成状态写入Redis失败，按本机并发控制继续 userId={} kpId={} err={}",
                    userId, knowledgePointId, e.getMessage());
        }
        return true;
    }

    public void finish(Long userId, Long knowledgePointId) {
        localGenerating.remove(key(userId, knowledgePointId));
        try {
            redisTemplate.delete(generatingKey(userId, knowledgePointId));
        } catch (Exception e) {
            log.debug("清理AI生成中状态失败 userId={} kpId={} err={}",
                    userId, knowledgePointId, e.getMessage());
        }
    }

    public boolean isGenerating(Long userId, Long knowledgePointId) {
        if (userId == null || knowledgePointId == null) {
            return false;
        }
        if (localGenerating.contains(key(userId, knowledgePointId))) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(
                    generatingKey(userId, knowledgePointId)));
        } catch (Exception e) {
            return false;
        }
    }

    private static String key(Long userId, Long knowledgePointId) {
        return userId + ":" + knowledgePointId;
    }

    private static String generatingKey(Long userId, Long knowledgePointId) {
        return "learning:recommendation:ai:generating:" + userId + ":" + knowledgePointId;
    }
}
