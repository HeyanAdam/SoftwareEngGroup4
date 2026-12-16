package com.group4.kaoyan.modules.today.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 今日页缓存失效的唯一出口（契约 §3.4、手册 §9.2）。
 *
 * <p>其他模块（任务、答题、推荐、通知、备考目标）只调这里，不各自拼
 * {@code today:overview:} Key，避免有人拼错前缀导致「改了数据但页面不变」。</p>
 *
 * <p>事务边界：{@link #evictAfterCommit(Long)} 把删除动作注册到
 * {@code afterCommit}，保证「先提交、后删缓存」，不会出现删完缓存又被回滚事务写回旧值。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TodayCacheEvictor {

    private final TodayCacheService cacheService;

    /** 立即删除（无事务场景，或事务已经提交后的回调里使用）。 */
    public void evict(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            cacheService.evict(userId);
        } catch (Exception e) {
            // TodayCacheService 内部已兜异常，这里再兜一层，保证业务调用点绝不因缓存失败而回滚。
            log.warn("今日页缓存失效失败 userId={}：{}", userId, e.getMessage());
        }
    }

    /**
     * 事务提交后删除。无事务上下文（单元测试、只读调用）时直接删除。
     *
     * <p>只在提交成功后执行；回滚时不删缓存，因为数据库没有变化。</p>
     */
    public void evictAfterCommit(Long userId) {
        if (userId == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    evict(userId);
                }
            });
        } else {
            evict(userId);
        }
    }
}