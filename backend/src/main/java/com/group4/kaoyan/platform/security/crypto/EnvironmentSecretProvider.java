package com.group4.kaoyan.platform.security.crypto;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 默认实现：从 Spring Environment 读（即 yml + 环境变量 + 启动参数）。
 *
 * <p>{@code @ConditionalOnMissingBean} 只对 {@code @Bean} 方法生效，所以这里用
 * "配置类 + @Bean" 的方式注册，见 {@link SecretProviderConfig}。</p>
 */
@RequiredArgsConstructor
public class EnvironmentSecretProvider implements SecretProvider {

    private final Environment environment;

    @Override
    public String get(String key) {
        return environment.getProperty(key);
    }
}
