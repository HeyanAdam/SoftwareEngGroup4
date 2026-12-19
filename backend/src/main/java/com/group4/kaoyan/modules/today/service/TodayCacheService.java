package com.group4.kaoyan.modules.today.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.cache.CacheTtlPolicy;
import com.group4.kaoyan.modules.today.dto.TodayOverviewVO;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 今日页缓存（契约 §5.4、手册 §9）。
 *
 * <p>四条硬约定：</p>
 * <ol>
 *   <li>Key 固定 {@code today:overview:{userId}}，TTL 60 秒，永不写无 TTL 的永久 Key；</li>
 *   <li>只缓存本人聚合结果，Key 里带 userId，天然隔离；</li>
 *   <li>读 / 写 / 反序列化任何一步异常都只记 WARN，然后当作未命中，由调用方回退数据库聚合；</li>
 *   <li>缓存 IO 单独 300ms 上限，Redis 卡住时不会把今日页拖到 5 秒以上。</li>
 * </ol>
 *
 * <p>缓存内容是用户自己的任务标题、错题摘要与答疑预览，不含 token、密码或他人数据。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TodayCacheService {

    /** Key 前缀，后接 userId。 */
    public static final String KEY_PREFIX = "today:overview:";
    /** 契约固定 60 秒。 */
    public static final Duration TTL = Duration.ofSeconds(60);
    /** 单次缓存 IO 上限。 */
    public static final long IO_TIMEOUT_MILLIS = 300L;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    private final ExecutorService cacheExecutor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "today-cache-io");
        thread.setDaemon(true);
        return thread;
    });

    public static String keyOf(Long userId) {
        return KEY_PREFIX + userId;
    }

    /** 命中返回聚合结果；未命中、异常、超时都返回空，由调用方走真实聚合。 */
    public Optional<TodayOverviewVO> get(Long userId) {
        if (userId == null) {
            return Optional.empty();
        }
        String key = keyOf(userId);
        Future<String> future = cacheExecutor.submit(() -> redisTemplate.opsForValue().get(key));
        try {
            String json = future.get(IO_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, TodayOverviewVO.class));
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("今日页缓存读取超时（>{}ms），回退数据库聚合 key={}", IO_TIMEOUT_MILLIS, key);
            return Optional.empty();
        } catch (Exception e) {
            future.cancel(true);
            log.warn("今日页缓存读取失败，回退数据库聚合 key={}：{}", key, e.getMessage());
            return Optional.empty();
        }
    }

    /** 写入缓存，TTL 60 秒；失败不影响本次响应。 */
    public void put(Long userId, TodayOverviewVO overview) {
        if (userId == null || overview == null) {
            return;
        }
        String key = keyOf(userId);
        Future<?> future = cacheExecutor.submit(() -> {
            try {
                redisTemplate.opsForValue()
                        .set(key, objectMapper.writeValueAsString(overview), CacheTtlPolicy.jittered(TTL));
            } catch (Exception e) {
                throw new IllegalStateException(e.getMessage(), e);
            }
        });
        try {
            future.get(IO_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.warn("今日页缓存写入超时（>{}ms），本次响应照常返回 key={}", IO_TIMEOUT_MILLIS, key);
        } catch (Exception e) {
            future.cancel(true);
            log.warn("今日页缓存写入失败，本次响应照常返回 key={}：{}", key, e.getMessage());
        }
    }

    /** 删除缓存；Redis 异常只记日志，向上不抛。 */
    public void evict(Long userId) {
        if (userId == null) {
            return;
        }
        String key = keyOf(userId);
        try {
            redisTemplate.delete(key);
        } catch (Exception e) {
            log.warn("今日页缓存删除失败 userId={} key={}：{}", userId, key, e.getMessage());
        }
    }

    @PreDestroy
    public void shutdown() {
        cacheExecutor.shutdownNow();
    }
}