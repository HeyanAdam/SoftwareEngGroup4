package com.group4.kaoyan.platform.security.crypto;

/**
 * 密钥/敏感配置的读取入口（KMS 扩展点）。
 *
 * <p><b>为什么要抽这一层</b>：现在密钥从环境变量读，课程项目够用；但生产环境通常要求
 * 密钥托管在 KMS / 配置中心（可审计、可轮换、不进进程环境变量）。如果代码里直接
 * {@code environment.getProperty(...)}，将来接 KMS 就要改遍所有读取点。</p>
 *
 * <p>接 KMS 的成本：写一个 {@code KmsSecretProvider implements SecretProvider}
 * 并标注 {@code @Component}，把 {@link EnvironmentSecretProvider} 上的
 * {@code @ConditionalOnMissingBean} 让位即可，业务代码零改动。</p>
 */
public interface SecretProvider {

    /**
     * 按 key 取明文值。
     *
     * @return 不存在时返回 {@code null}（不要抛异常，调用方用"缺失即 fail-fast"的策略）
     */
    String get(String key);
}
