package com.group4.kaoyan.common.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.modules.auth.entity.SysPermission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * 权限字典静态热点缓存（M1 静态热点 / M5 穿透 · 击穿 · 雪崩）。
 *
 * <p>权限字典属于<b>静态参考数据</b>：变更频率极低，却在角色授权、权限矩阵等页面被反复读取，
 * 因此纳入 Redis 长 TTL 缓存，而不是每次请求联表查库。</p>
 *
 * <p>三类缓存问题的处理口径：</p>
 * <ul>
 *   <li><b>穿透</b>：数据库无数据时写入短 TTL 空值标记（60s），挡住对不存在权限码的反复探测；</li>
 *   <li><b>击穿</b>：缓存重建走 Redis 互斥锁（SETNX），同一热点 Key 同一时刻只有一个线程回源数据库，
 *       其余线程等待后重读缓存，不并发打库；</li>
 *   <li><b>雪崩</b>：TTL 带 ±10% 随机抖动，避免大批 Key 同时过期；回源失败只记 WARN，由调用方降级直查库。</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionDictionaryCache {

    /** 缓存 Key；v1 为版本段，口径调整时整批失效。 */
    public static final String KEY = "admin:permission:dict:v1";

    /** 重建互斥锁 Key。 */
    private static final String LOCK_KEY = "lock:" + KEY;

    /** 空值标记：数据库暂无权限记录时写入，短 TTL 防穿透。 */
    private static final String NULL_MARKER = "__NULL__";

    /** 静态字典基准 TTL：30 分钟（叠加抖动后落在 27~33 分钟）。 */
    private static final Duration BASE_TTL = Duration.ofMinutes(30);

    /** 空值标记 TTL：60 秒。 */
    private static final Duration NULL_TTL = Duration.ofSeconds(60);

    /** 重建锁持有时间：30 秒，防死锁。 */
    private static final Duration LOCK_TTL = Duration.ofSeconds(30);

    /** 未抢到锁的线程等待重读缓存的时间。 */
    private static final long RETRY_WAIT_MILLIS = 50L;

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 读取权限字典；未命中时持锁回源加载并回填缓存。
     *
     * @param loader 数据库查询回源，调用方传入
     * @return 权限字典，永不返回 null；无数据时返回空列表
     */
    public List<SysPermission> getOrLoad(Supplier<List<SysPermission>> loader) {
        Optional<String> cached = read(KEY);
        if (cached.isPresent()) {
            if (NULL_MARKER.equals(cached.get())) {
                return List.of();
            }
            return decode(cached.get());
        }

        boolean locked = tryLock();
        if (locked) {
            try {
                List<SysPermission> fresh = loader.get();
                write(fresh);
                return fresh == null ? List.of() : fresh;
            } catch (Exception e) {
                log.warn("权限字典回源失败，降级直查库：{}", e.getMessage());
                try {
                    List<SysPermission> fallback = loader.get();
                    return fallback == null ? List.of() : fallback;
                } catch (Exception ex) {
                    log.warn("权限字典回源二次失败：{}", ex.getMessage());
                    return List.of();
                }
            } finally {
                releaseLock();
            }
        }

        // 未抢到锁：短暂等待后重读缓存，避免并发重建击穿数据库
        sleep(RETRY_WAIT_MILLIS);
        Optional<String> retry = read(KEY);
        if (retry.isPresent()) {
            if (NULL_MARKER.equals(retry.get())) {
                return List.of();
            }
            return decode(retry.get());
        }
        // 缓存仍未就绪：本轮直接回源，不阻塞页面
        List<SysPermission> fallback = loader.get();
        return fallback == null ? List.of() : fallback;
    }

    /** 写操作后失效字典缓存（配合 CacheEvictSupport 的事务后失效 / 延迟双删）。 */
    public void evict() {
        try {
            redisTemplate.delete(KEY);
        } catch (Exception e) {
            log.warn("权限字典缓存删除失败：{}", e.getMessage());
        }
    }

    private void write(List<SysPermission> fresh) {
        try {
            if (fresh == null || fresh.isEmpty()) {
                redisTemplate.opsForValue().set(KEY, NULL_MARKER, NULL_TTL);
                return;
            }
            String json = objectMapper.writeValueAsString(fresh);
            redisTemplate.opsForValue().set(KEY, json, CacheTtlPolicy.jittered(BASE_TTL));
        } catch (Exception e) {
            log.warn("权限字典缓存写入失败：{}", e.getMessage());
        }
    }

    private List<SysPermission> decode(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<SysPermission>>() {
            });
        } catch (Exception e) {
            log.warn("权限字典缓存反序列化失败，按未命中处理：{}", e.getMessage());
            return List.of();
        }
    }

    private Optional<String> read(String key) {
        try {
            String value = redisTemplate.opsForValue().get(key);
            return Optional.ofNullable(value);
        } catch (Exception e) {
            log.warn("权限字典缓存读取失败：{}", e.getMessage());
            return Optional.empty();
        }
    }

    private boolean tryLock() {
        try {
            Boolean acquired = redisTemplate.opsForValue()
                    .setIfAbsent(LOCK_KEY, "1", LOCK_TTL);
            return Boolean.TRUE.equals(acquired);
        } catch (Exception e) {
            log.warn("权限字典重建锁获取失败，按未持锁处理：{}", e.getMessage());
            return false;
        }
    }

    private void releaseLock() {
        try {
            redisTemplate.delete(LOCK_KEY);
        } catch (Exception ignored) {
            // 锁 TTL 兜底，释放失败不影响业务
        }
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
