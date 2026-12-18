package com.group4.kaoyan.platform.security.crypto;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 字段加密/盲索引密钥的持有者。
 *
 * <p><b>为什么用静态持有 + 启动时注入</b>：MyBatis 的
 * {@code TypeHandler} 由 SqlSessionFactory 通过无参构造创建，不是 Spring Bean，
 * 拿不到 {@code @Value}。这里用一个 Spring Bean 在启动时把密钥放进静态字段，
 * TypeHandler 直接用。这是 MyBatis 自定义 TypeHandler 的常规做法。</p>
 *
 * <p>密钥来自 {@code kaoyan.security.db-key} / {@code kaoyan.security.blind-index-key}，
 * 通常由环境变量注入；dev 有演示默认值。</p>
 */
@Slf4j
@Component
public class FieldCryptoKeyHolder {

    private final Environment environment;

    private static volatile byte[] dbKey;
    private static volatile byte[] blindIndexKey;

    public FieldCryptoKeyHolder(Environment environment) {
        this.environment = environment;
    }

    /** public 仅为让单测能手工触发一次初始化（生产由 Spring 调用）。 */
    @PostConstruct
    public void init() {
        dbKey = SecretKeys.decodeOrNull(SecretKeys.DB_KEY_PROPERTY,
                environment.getProperty(SecretKeys.DB_KEY_PROPERTY));
        blindIndexKey = SecretKeys.decodeOrNull(SecretKeys.BLIND_INDEX_KEY_PROPERTY,
                environment.getProperty(SecretKeys.BLIND_INDEX_KEY_PROPERTY));

        if (dbKey == null) {
            // 不在这里抛异常：没有配置密钥的项目（比如只跑单测）也能启动，
            // 真正需要加密/解密时由 requireDbKey() 明确报错。
            log.warn("未配置 {}，数据库敏感字段将无法加解密（生产必须配置）", SecretKeys.DB_KEY_PROPERTY);
        } else {
            log.info("数据库字段加密已启用（AES-256-GCM）");
        }
        if (blindIndexKey == null) {
            log.warn("未配置 {}，email_hash 盲索引将无法计算（生产必须配置）", SecretKeys.BLIND_INDEX_KEY_PROPERTY);
        }
    }

    public static byte[] dbKey() {
        return dbKey;
    }

    public static byte[] requireDbKey() {
        byte[] key = dbKey;
        if (key == null) {
            throw new IllegalStateException("缺少 " + SecretKeys.DB_KEY_PROPERTY + "，无法进行数据库字段加解密");
        }
        return key;
    }

    public static byte[] requireBlindIndexKey() {
        byte[] key = blindIndexKey;
        if (key == null) {
            throw new IllegalStateException("缺少 " + SecretKeys.BLIND_INDEX_KEY_PROPERTY + "，无法计算盲索引");
        }
        return key;
    }
}
