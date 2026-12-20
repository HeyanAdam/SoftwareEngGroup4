package com.group4.kaoyan.platform.security.crypto;

import java.util.Base64;

/**
 * 密钥读取的统一入口。
 *
 * <p>设计原则（答辩会问"密钥放哪"）：</p>
 * <ul>
 *   <li><b>仓库里不放密钥</b>：所有密钥默认值都是空串，真实值由环境变量或
 *       {@code deploy/.env} 注入，{@code application*.yml} 里只留占位符。</li>
 *   <li><b>三把密钥互相独立</b>：配置加密、数据库字段加密、盲索引 HMAC 用不同密钥，
 *       任何一把泄露都不会连累另外两把。</li>
 *   <li><b>长度硬校验</b>：AES-256 要求 32 字节，HMAC-SHA256 也要求 32 字节，
 *       长度不对直接启动失败，避免"配了个弱密钥还能跑"。</li>
 * </ul>
 *
 * <p>取值格式统一为 Base64（32 字节原始密钥编码后是 44 个字符），
 * 生成方式见 {@code ConfigCipherCli}。</p>
 */
public final class SecretKeys {

    /** 配置项加密密钥（yml 里 ENC(...) 用）。 */
    public static final String CONFIG_KEY_PROPERTY = "kaoyan.security.config-key";
    /** 数据库敏感字段加密密钥（TypeHandler 用）。 */
    public static final String DB_KEY_PROPERTY = "kaoyan.security.db-key";
    /** 盲索引 HMAC 密钥（email_hash 等可检索摘要用）。 */
    public static final String BLIND_INDEX_KEY_PROPERTY = "kaoyan.security.blind-index-key";

    /** AES-256 / HMAC-SHA256 都按 32 字节处理。 */
    public static final int KEY_BYTES = 32;

    private SecretKeys() {
    }

    /**
     * 把 Base64 字符串还原成密钥字节，并在长度不符时给出可操作的错误信息。
     *
     * @param property 配置项名，仅用于错误提示
     * @param raw      Base64 密钥；允许为空（表示"没配置"）
     * @return 32 字节密钥；{@code raw} 为空时返回 {@code null}
     */
    public static byte[] decodeOrNull(String property, String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        byte[] key;
        try {
            key = Base64.getDecoder().decode(raw.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    property + " 不是合法的 Base64，请用 ConfigCipherCli 重新生成", e);
        }
        if (key.length != KEY_BYTES) {
            throw new IllegalStateException(
                    property + " 长度必须是 " + KEY_BYTES + " 字节（当前 " + key.length + "），请用 ConfigCipherCli 重新生成");
        }
        return key;
    }

    /**
     * 要求必须配置的密钥：缺失时直接失败，而不是悄悄降级成明文。
     *
     * <p>这一点很重要：如果"密钥没配就用明文"，等于加密形同虚设，
     * 而且线上漏配不会有人发现。这里选择 fail-fast。</p>
     */
    public static byte[] require(String property, String raw) {
        byte[] key = decodeOrNull(property, raw);
        if (key == null) {
            throw new IllegalStateException(
                    "缺少密钥 " + property + "，请设置环境变量（如 KAOYAN_CONFIG_KEY）或写入 deploy/.env");
        }
        return key;
    }
}
