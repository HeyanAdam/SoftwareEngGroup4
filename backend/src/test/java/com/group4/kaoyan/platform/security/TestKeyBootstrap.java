package com.group4.kaoyan.platform.security;

import com.group4.kaoyan.platform.security.crypto.FieldCryptoKeyHolder;
import com.group4.kaoyan.platform.security.crypto.SecretKeys;
import org.springframework.mock.env.MockEnvironment;

import java.util.Base64;

/**
 * 测试专用：把两把密钥塞进 {@link FieldCryptoKeyHolder} 的静态持有者里。
 *
 * <p>生产环境由 Spring 启动时注入，单测里没有容器，只能手工触发一次 init()。
 * 密钥是写死的假值，只用于测试，不得出现在任何配置文件。</p>
 */
public final class TestKeyBootstrap {

    /** 32 字节测试密钥（AES-256 要求正好 32 字节）。 */
    public static final byte[] DB_KEY = "0123456789abcdef0123456789abcdef".getBytes();

    private TestKeyBootstrap() {
    }

    public static void init() {
        MockEnvironment env = new MockEnvironment()
                .withProperty(SecretKeys.DB_KEY_PROPERTY, Base64.getEncoder().encodeToString(DB_KEY))
                .withProperty(SecretKeys.BLIND_INDEX_KEY_PROPERTY,
                        Base64.getEncoder().encodeToString("blind-index-key-0123456789abcdef".getBytes()));
        new FieldCryptoKeyHolder(new com.group4.kaoyan.platform.security.crypto.EnvironmentSecretProvider(env)).init();
    }
}
