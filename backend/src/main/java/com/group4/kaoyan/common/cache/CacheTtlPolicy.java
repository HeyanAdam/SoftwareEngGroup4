package com.group4.kaoyan.common.cache;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 缓存 TTL 策略（M3 抖动 / M5 雪崩防护）。
 *
 * <p>所有缓存 Key 的有效期都要带随机抖动，避免一批热点数据在同一时刻集中过期，
 * 导致瞬间大量请求击穿到数据库（雪崩）。抖动比例默认 ±10%。</p>
 */
public final class CacheTtlPolicy {

    /** 默认抖动比例：基准 TTL 的 ±10%。 */
    public static final double DEFAULT_JITTER_RATIO = 0.10;

    private CacheTtlPolicy() {
    }

    /**
     * 在基准 TTL 上叠加随机抖动。
     *
     * @param base   基准有效期
     * @param ratio 抖动比例，如 0.10 表示上下浮动 10%
     * @return 抖动后的有效期，不小于 1 秒
     */
    public static Duration jittered(Duration base, double ratio) {
        if (base == null || base.isZero() || base.isNegative()) {
            return Duration.ofSeconds(1);
        }
        double r = Math.max(0.0, Math.min(ratio, 0.5));
        double factor = 1.0 - r + ThreadLocalRandom.current().nextDouble(0, r * 2);
        long millis = Math.max(1000, Math.round(base.toMillis() * factor));
        return Duration.ofMillis(millis);
    }

    /** 使用默认 ±10% 抖动。 */
    public static Duration jittered(Duration base) {
        return jittered(base, DEFAULT_JITTER_RATIO);
    }
}
