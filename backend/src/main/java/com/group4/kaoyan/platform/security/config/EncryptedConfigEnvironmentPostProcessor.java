package com.group4.kaoyan.platform.security.config;

import com.group4.kaoyan.platform.security.crypto.ConfigCipher;
import com.group4.kaoyan.platform.security.crypto.SecretKeys;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 敏感配置解密：把 {@code application*.yml / .properties / deploy/.env} 里
 * 形如 {@code ENC(...)} 的值在容器启动前替换成明文。
 *
 * <p><b>为什么用 EnvironmentPostProcessor 而不是在业务代码里解密</b>：
 * 配置在被 {@code @Value}、{@code DataSource} 读取之前就必须是明文，
 * 否则连接池拿到密文会直接连不上库。EnvironmentPostProcessor 是 Spring Boot
 * 官方提供的"配置加载完成、Bean 创建之前"的钩子，时机正好。</p>
 *
 * <p><b>实现方式</b>：不修改原有 PropertySource（YAML 的 list 结构容易被改坏），
 * 而是扫出所有 ENC 值，解密后放进一个优先级最高的
 * {@link MapPropertySource} 覆盖同名配置。</p>
 *
 * <p><b>fail-fast</b>：发现 ENC 值但没配密钥时直接抛异常终止启动。
 * 绝不"解不开就用密文/明文凑合"，否则等于把加密做成摆设。</p>
 */
public class EncryptedConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    /**
     * 覆盖值的 PropertySource 名称，排查问题时能在 /actuator/env 里看到。
     */
    static final String OVERRIDE_SOURCE_NAME = "encryptedConfigOverrides";

    /**
     * 必须排在 Spring Boot 的 {@code ConfigDataEnvironmentPostProcessor}
     * （order = HIGHEST_PRECEDENCE + 10）之后，否则 application.yml 还没加载，
     * 扫不到任何 ENC 值。
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Map<String, Object> overrides = new LinkedHashMap<>();
        byte[] key = null;

        for (PropertySource<?> source : environment.getPropertySources()) {
            if (!(source instanceof EnumerablePropertySource<?> enumerable)) {
                continue;
            }
            for (String name : enumerable.getPropertyNames()) {
                Object value = enumerable.getProperty(name);
                if (!(value instanceof String text) || !ConfigCipher.isEncrypted(text)) {
                    continue;
                }
                // 首次遇到密文时才要求密钥：没有密文的环境（如纯单测）完全不受影响
                if (key == null) {
                    key = SecretKeys.require(SecretKeys.CONFIG_KEY_PROPERTY,
                            environment.getProperty(SecretKeys.CONFIG_KEY_PROPERTY));
                }
                overrides.put(name, ConfigCipher.decryptIfNeeded(text, key));
            }
        }

        if (overrides.isEmpty()) {
            return;
        }
        environment.getPropertySources().addFirst(new MapPropertySource(OVERRIDE_SOURCE_NAME, overrides));
        // 此阶段日志系统尚未初始化，用标准输出留一条可追溯记录
        System.out.println("[security] 已解密 " + overrides.size() + " 项敏感配置："
                + String.join(", ", overrides.keySet()));
    }
}
