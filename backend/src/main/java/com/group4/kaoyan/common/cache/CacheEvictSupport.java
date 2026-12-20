package com.group4.kaoyan.common.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 缓存失效支撑（M4 事务后失效 + 延迟双删）。
 *
 * <p>两条一致性原则：</p>
 * <ul>
 *   <li><b>事务提交后再删缓存</b>：删除动作注册到 {@code afterCommit}，避免事务回滚后
 *       缓存已被清空、下一次请求又把数据库旧值读回来；无事务上下文时立即删除。</li>
 *   <li><b>延迟双删</b>：删完缓存后，经过一个短暂窗口再删一次，覆盖「并发线程在第一次删缓存
 *       后读到旧库值、又把旧值写回缓存」的时间窗。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheEvictSupport {

    /** 延迟双删的默认间隔：500ms，覆盖一次数据库读写 + 缓存回写的典型窗口。 */
    public static final long DEFAULT_DOUBLE_DELAY_MILLIS = 500L;

    private final StringRedisTemplate redisTemplate;

    /** 延迟删除调度器：守护线程，不阻塞 JVM 停机。 */
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1, runnable -> {
        Thread thread = new Thread(runnable, "cache-double-delete");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * 事务提交后执行删除；无事务上下文时直接执行。
     *
     * @param deleteAction 缓存删除动作，内部必须自行兜住 Redis 异常，不允许抛回业务层
     */
    public void evictAfterCommit(Runnable deleteAction) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runSafe(deleteAction);
                }
            });
        } else {
            runSafe(deleteAction);
        }
    }

    /**
     * 延迟双删：提交后立即删一次，延迟 {@code delayMillis} 再删一次。
     *
     * @param deleteAction 缓存删除动作
     * @param delayMillis  第二次删除的延迟毫秒数
     */
    public void evictWithDoubleDelete(Runnable deleteAction, long delayMillis) {
        long delay = Math.max(0, delayMillis);
        evictAfterCommit(() -> {
            runSafe(deleteAction);
            scheduler.schedule(() -> runSafe(deleteAction), delay, TimeUnit.MILLISECONDS);
        });
    }

    /** 按 Key 列表删除；Redis 异常只记日志，不向上抛。 */
    public void deleteKeys(String... keys) {
        if (keys == null || keys.length == 0) {
            return;
        }
        try {
            redisTemplate.delete(List.of(keys));
        } catch (Exception e) {
            log.warn("缓存批量删除失败 keys={}：{}", List.of(keys), e.getMessage());
        }
    }

    private void runSafe(Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.warn("缓存失效动作执行失败：{}", e.getMessage());
        }
    }
}
