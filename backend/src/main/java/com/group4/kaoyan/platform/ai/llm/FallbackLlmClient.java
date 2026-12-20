package com.group4.kaoyan.platform.ai.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 主端点（服务器上的本地大模型）不可用时改调兜底端点（官方 API）。
 *
 * <p>只在「一个字都还没吐出来」时切换：已经吐过内容再换端点会让回答重复，
 * 这类失败交给上层按原有逻辑报错并整条重跑。鉴权失败、限流、请求被拒都不兜底，
 * 避免把配置错误静默掩盖成「兜底也失败了」。</p>
 *
 * <p>兜底默认关闭（{@code kaoyan.llm.fallback.enabled=false}），关闭时行为与单端点完全一致。</p>
 */
@Slf4j
@Component
@Primary
@ConditionalOnProperty(name = "kaoyan.ai.provider", havingValue = "openai", matchIfMissing = true)
public class FallbackLlmClient implements LlmClient {

    private static final Set<String> FALLBACK_CODES = Set.of(
            LlmStreamException.NETWORK_ERROR,
            LlmStreamException.TIMEOUT,
            LlmStreamException.UPSTREAM_ERROR,
            LlmStreamException.UPSTREAM_STREAM_CLOSED);
    private static final Set<Integer> NON_FALLBACK_STATUS = Set.of(400, 401, 403, 404, 422);

    private final AiProperties.Llm primaryCfg;
    private final AiProperties.Fallback fallbackCfg;
    private final LlmClient primary;
    private final LlmClient fallback;
    private final boolean enabled;
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicLong cooldownUntil = new AtomicLong();
    private volatile String lastModel;

    public FallbackLlmClient(AiProperties props, ObjectMapper objectMapper) {
        this.primaryCfg = props.getLlm();
        AiProperties.Fallback configured = primaryCfg.getFallback();
        this.fallbackCfg = configured == null ? new AiProperties.Fallback() : configured;
        this.enabled = fallbackCfg.isEnabled()
                && !isBlank(fallbackCfg.getApiKey())
                && !isBlank(fallbackCfg.getBaseUrl());
        this.primary = new OpenAiLlmClient(objectMapper, primaryCfg);
        this.fallback = new OpenAiLlmClient(objectMapper, fallbackCfg);
        this.lastModel = primaryCfg.getModel();
        if (enabled) {
            log.info("LLM 兜底已启用：主端点 {} 不可用时改调 {}", primaryCfg.getModel(), fallbackCfg.getModel());
        } else {
            log.info("LLM 兜底未启用（enabled=false 或缺少 Key），主端点失败将直接报错");
        }
    }

    @Override
    public String modelName() {
        return lastModel;
    }

    @Override
    public Flux<String> streamChat(List<Msg> messages) {
        if (!enabled) {
            return primary.streamChat(messages);
        }
        if (inCooldown()) {
            return fallbackStream(messages, "主端点冷却中");
        }
        AtomicInteger emitted = new AtomicInteger();
        AtomicBoolean usedFallback = new AtomicBoolean();
        return primary.streamChat(messages)
                .timeout(Duration.ofSeconds(Math.max(1, fallbackCfg.getFirstTokenTimeoutSeconds())))
                .doOnNext(chunk -> emitted.incrementAndGet())
                .onErrorResume(error -> {
                    if (!canFallback(error, emitted.get())) {
                        return Mono.error(error);
                    }
                    usedFallback.set(true);
                    recordFailure();
                    lastModel = fallbackCfg.getModel();
                    log.warn("LLM 主端点不可用，切换兜底 code={} status={} emitted={} cooldownUntil={}",
                            codeOf(error), statusOf(error), emitted.get(), cooldownUntil.get());
                    return fallback.streamChat(messages);
                })
                .doOnComplete(() -> {
                    if (!usedFallback.get()) {
                        failures.set(0);
                        lastModel = primaryCfg.getModel();
                    }
                });
    }

    @Override
    public String chat(List<Msg> messages) {
        if (!enabled) {
            return primary.chat(messages);
        }
        if (inCooldown()) {
            lastModel = fallbackCfg.getModel();
            log.warn("LLM 主端点冷却中，直接走兜底端点 model={}", fallbackCfg.getModel());
            return fallback.chat(messages);
        }
        try {
            String answer = primary.chat(messages);
            markPrimaryHealthy();
            return answer;
        } catch (RuntimeException error) {
            return fallbackAfterFailure(error, () -> fallback.chat(messages));
        }
    }

    @Override
    public String chatJson(List<Msg> messages, String schemaName, Map<String, Object> schema) {
        return chatJson(messages, schemaName, schema, primaryCfg.getTemperature());
    }

    @Override
    public String chatJson(List<Msg> messages, String schemaName, Map<String, Object> schema,
                           double temperature) {
        if (!enabled) {
            return primary.chatJson(messages, schemaName, schema, temperature);
        }
        if (inCooldown()) {
            lastModel = fallbackCfg.getModel();
            log.warn("LLM 主端点冷却中，直接走兜底端点 model={}", fallbackCfg.getModel());
            return fallback.chatJson(messages, schemaName, schema, temperature);
        }
        try {
            String answer = primary.chatJson(messages, schemaName, schema, temperature);
            markPrimaryHealthy();
            return answer;
        } catch (RuntimeException error) {
            return fallbackAfterFailure(error, () -> fallback.chatJson(messages, schemaName, schema, temperature));
        }
    }

    private Flux<String> fallbackStream(List<Msg> messages, String reason) {
        lastModel = fallbackCfg.getModel();
        log.warn("LLM {}，直接走兜底端点 model={}", reason, fallbackCfg.getModel());
        return fallback.streamChat(messages);
    }

    private String fallbackAfterFailure(RuntimeException error, java.util.function.Supplier<String> fallbackCall) {
        if (!canFallback(error, 0)) {
            throw error;
        }
        recordFailure();
        lastModel = fallbackCfg.getModel();
        log.warn("LLM 主端点不可用，切换兜底 code={} status={} cooldownUntil={}",
                codeOf(error), statusOf(error), cooldownUntil.get());
        try {
            return fallbackCall.get();
        } catch (RuntimeException fallbackError) {
            error.addSuppressed(fallbackError);
            throw error;
        }
    }

    private void markPrimaryHealthy() {
        failures.set(0);
        lastModel = primaryCfg.getModel();
    }

    private boolean canFallback(Throwable error, int emitted) {
        if (emitted > 0) {
            return false;
        }
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof LlmStreamException llm) {
                return FALLBACK_CODES.contains(llm.getCode())
                        && !NON_FALLBACK_STATUS.contains(llm.getUpstreamStatus());
            }
            if (cause instanceof TimeoutException) {
                return true;
            }
            cause = cause.getCause();
        }
        return false;
    }

    private void recordFailure() {
        if (failures.incrementAndGet() >= Math.max(1, fallbackCfg.getFailureThreshold())) {
            cooldownUntil.set(System.currentTimeMillis()
                    + Math.max(1, fallbackCfg.getCooldownSeconds()) * 1000L);
        }
    }

    private boolean inCooldown() {
        return System.currentTimeMillis() < cooldownUntil.get();
    }

    private static String codeOf(Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof LlmStreamException llm) {
                return llm.getCode();
            }
            cause = cause.getCause();
        }
        return error.getClass().getSimpleName();
    }

    private static int statusOf(Throwable error) {
        Throwable cause = error;
        while (cause != null) {
            if (cause instanceof LlmStreamException llm) {
                return llm.getUpstreamStatus();
            }
            cause = cause.getCause();
        }
        return 0;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
