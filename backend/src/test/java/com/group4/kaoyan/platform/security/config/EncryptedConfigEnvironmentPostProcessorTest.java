package com.group4.kaoyan.platform.security.config;

import com.group4.kaoyan.platform.security.crypto.ConfigCipher;
import com.group4.kaoyan.platform.security.crypto.SecretKeys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 配置解密后处理器的测试：验证"ENC 值被替换成明文"以及"没密钥时直接失败"。
 *
 * <p>这里用 {@link MockEnvironment} 模拟 Spring 已经加载完 yml 的状态，
 * 不启动完整容器，跑得快也不依赖数据库。</p>
 */
@DisplayName("敏感配置解密")
class EncryptedConfigEnvironmentPostProcessorTest {

    private static final byte[] KEY = "0123456789abcdef0123456789abcdef".getBytes();
    private static final String KEY_B64 = Base64.getEncoder().encodeToString(KEY);

    private final EncryptedConfigEnvironmentPostProcessor processor =
            new EncryptedConfigEnvironmentPostProcessor();

    @Test
    @DisplayName("ENC 值被解密，且覆盖源优先级最高")
    void decryptsEncryptedValues() {
        Map<String, Object> config = new HashMap<>();
        config.put("spring.datasource.password",
                ConfigCipher.encryptToEnc("real-db-password", KEY));
        config.put("kaoyan.security.config-key", KEY_B64);
        config.put("normal.value", "unchanged");

        MockEnvironment env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("applicationConfig", config));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("real-db-password", env.getProperty("spring.datasource.password"));
        assertEquals("unchanged", env.getProperty("normal.value"));
        assertNotNull(env.getPropertySources().get(EncryptedConfigEnvironmentPostProcessor.OVERRIDE_SOURCE_NAME));
    }

    @Test
    @DisplayName("没有 ENC 值时不需要密钥，也不改变环境")
    void noEncryptedValuesIsNoop() {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("applicationConfig",
                Map.of("normal.value", "plain")));

        processor.postProcessEnvironment(env, new SpringApplication());

        assertEquals("plain", env.getProperty("normal.value"));
        assertNull(env.getPropertySources().get(EncryptedConfigEnvironmentPostProcessor.OVERRIDE_SOURCE_NAME));
    }

    @Test
    @DisplayName("有 ENC 值但缺密钥：启动直接失败，不降级成密文")
    void failsFastWithoutKey() {
        MockEnvironment env = new MockEnvironment();
        env.getPropertySources().addLast(new MapPropertySource("applicationConfig",
                Map.of("spring.datasource.password", ConfigCipher.encryptToEnc("x", KEY))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> processor.postProcessEnvironment(env, new SpringApplication()));
        assertTrue(ex.getMessage().contains(SecretKeys.CONFIG_KEY_PROPERTY));
    }
}
