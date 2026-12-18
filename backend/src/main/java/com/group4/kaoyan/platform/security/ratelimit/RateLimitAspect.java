package com.group4.kaoyan.platform.security.ratelimit;

import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.web.RequestContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * {@link RateLimit} 的实现：Redis 固定窗口计数。
 *
 * <p><b>为什么用固定窗口而不是令牌桶</b>：一次 INCR + 一次 EXPIRE 就能实现，
 * 原子、无状态、多实例共享；缺点是窗口边界可能放过接近 2 倍的流量。
 * 对"防刷"这个目标够用，真要平滑再换滑动窗口/令牌桶。</p>
 *
 * <p><b>Fail-open（Redis 故障时放行）</b>：限流是保护措施，不是业务前提。
 * 如果 Redis 挂了就拒绝所有请求，等于把"限流的可用性"凌驾于"业务可用性"之上——
 * 这是更严重的故障。所以这里捕获全部异常并放行，只记日志。</p>
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RateLimitAspect {

    private static final String KEY_PREFIX = "ratelimit:";

    private final StringRedisTemplate redisTemplate;
    private final Environment environment;

    @Around("@annotation(rule)")
    public Object around(ProceedingJoinPoint joinPoint, RateLimit rule) throws Throwable {
        // 开关：压测/本地调试可以整体关掉
        if (!environment.getProperty("kaoyan.security.rate-limit.enabled", Boolean.class, true)) {
            return joinPoint.proceed();
        }
        try {
            String key = buildKey(joinPoint, rule);
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                // 第一次访问时设置过期，避免 key 永久驻留
                redisTemplate.expire(key, Duration.ofSeconds(Math.max(rule.windowSeconds(), 1)));
            }
            if (count != null && count > rule.limit()) {
                throw new BizException(429, rule.message());
            }
        } catch (BizException e) {
            // 超限是业务结论，必须抛出去
            throw e;
        } catch (Exception e) {
            log.warn("限流计数失败，本次请求放行：{}", e.getMessage());
        }
        return joinPoint.proceed();
    }

    /** 键 = 业务键 + 身份（用户 id 或 IP），保证不同人、不同接口互不影响。 */
    private String buildKey(ProceedingJoinPoint joinPoint, RateLimit rule) {
        String biz = rule.key().isBlank()
                ? joinPoint.getSignature().getDeclaringType().getSimpleName() + "."
                    + joinPoint.getSignature().getName()
                : rule.key();
        return KEY_PREFIX + biz + ":" + identity(rule);
    }

    private String identity(RateLimit rule) {
        if (rule.perUser()) {
            try {
                return "u" + StpUtil.getLoginIdAsLong();
            } catch (Exception e) {
                // 未登录（比如公开接口）：退化为 IP
                return "ip" + RequestContext.clientIp();
            }
        }
        return "ip" + RequestContext.clientIp();
    }
}
