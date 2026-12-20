package com.group4.kaoyan.platform.security.crypto;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * 密钥来源的装配点。
 *
 * <p>容器里有别的 {@link SecretProvider}（例如将来接入的 KMS 实现）时，
 * 这个"读 Environment"的默认实现就不会注册。</p>
 */
@Configuration
public class SecretProviderConfig {

    @Bean
    @ConditionalOnMissingBean(SecretProvider.class)
    public SecretProvider environmentSecretProvider(Environment environment) {
        return new EnvironmentSecretProvider(environment);
    }
}
