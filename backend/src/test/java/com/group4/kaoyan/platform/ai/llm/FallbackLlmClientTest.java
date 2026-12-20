package com.group4.kaoyan.platform.ai.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.group4.kaoyan.common.config.AiProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 兜底端点验收：关闭时行为不变，开启时主端点连不上就改调兜底端点。
 * 两个端点都指向不可达端口，避免测试依赖外部服务。
 */
class FallbackLlmClientTest {

    private static final String UNREACHABLE = "http://127.0.0.1:1/v1";

    private AiProperties props(boolean fallbackEnabled) {
        AiProperties props = new AiProperties();
        props.getLlm().setBaseUrl(UNREACHABLE);
        props.getLlm().setApiKey("primary");
        props.getLlm().setConnectTimeoutSeconds(1);
        props.getLlm().setReadTimeoutSeconds(1);

        AiProperties.Fallback fallback = new AiProperties.Fallback();
        fallback.setEnabled(fallbackEnabled);
        fallback.setBaseUrl(UNREACHABLE);
        fallback.setApiKey("fallback");
        fallback.setConnectTimeoutSeconds(1);
        fallback.setReadTimeoutSeconds(1);
        props.getLlm().setFallback(fallback);
        return props;
    }

    private FallbackLlmClient client(boolean fallbackEnabled) {
        return new FallbackLlmClient(props(fallbackEnabled), new ObjectMapper());
    }

    @Test
    @DisplayName("兜底关闭：主端点失败原样抛出，不去碰兜底端点")
    void disabledShouldPropagatePrimaryError() {
        LlmStreamException error = assertThrows(LlmStreamException.class,
                () -> client(false).chat(List.of(LlmClient.Msg.user("hi"))));

        assertEquals(LlmStreamException.NETWORK_ERROR, error.getCode());
        assertFalse(hasFallbackError(error), "兜底关闭时不应出现兜底端点的异常");
    }

    @Test
    @DisplayName("兜底开启：兜底端点也失败时抛主端点异常，并把兜底异常挂在 suppressed 上")
    void enabledShouldTryFallbackAndKeepPrimaryError() {
        LlmStreamException error = assertThrows(LlmStreamException.class,
                () -> client(true).chat(List.of(LlmClient.Msg.user("hi"))));

        assertEquals(LlmStreamException.NETWORK_ERROR, error.getCode());
        assertTrue(hasFallbackError(error), "兜底端点失败应挂在主端点异常上");
    }

    private boolean hasFallbackError(Throwable error) {
        for (Throwable suppressed : error.getSuppressed()) {
            if (suppressed instanceof LlmStreamException) {
                return true;
            }
        }
        return false;
    }

    @Test
    @DisplayName("配置绑定：kaoyan.llm.fallback.* 能绑到嵌套对象上")
    void fallbackPropertiesShouldBind() {
        AiProperties bound = new Binder(new MapConfigurationPropertySource(Map.of(
                "kaoyan.llm.fallback.enabled", "true",
                "kaoyan.llm.fallback.model", "deepseek-chat")))
                .bind("kaoyan", AiProperties.class)
                .get();

        assertNotNull(bound.getLlm().getFallback());
        assertTrue(bound.getLlm().getFallback().isEnabled());
        assertEquals("deepseek-chat", bound.getLlm().getFallback().getModel());
    }
}
