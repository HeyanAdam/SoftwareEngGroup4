package com.group4.kaoyan.platform.security.crypto;

import java.nio.charset.StandardCharsets;

/**
 * 数据库敏感字段的加解密（复用 {@link ConfigCipher} 的 AES-GCM 实现，只是换一把密钥）。
 *
 * <p><b>为什么要加 {@code enc:v1:} 前缀</b>：
 * 库里已经存在历史明文数据（比如 sys_user.email），上线加密后不能要求
 * "一次性把数据洗完"——读取时遇到没有前缀的值直接当明文返回，
 * 有前缀才解密。这样新旧数据可以共存，回填脚本也能幂等重跑。</p>
 *
 * <p>{@code v1} 是版本号，将来换算法时老数据仍能按 v1 解密。</p>
 */
public final class FieldCipher {

    /** 密文前缀：冒号分隔，方便将来扩展 v2。 */
    public static final String PREFIX = "enc:v1:";

    private FieldCipher() {
    }

    /** 是否已经是本方案的密文。 */
    public static boolean isEncrypted(String value) {
        return value != null && value.startsWith(PREFIX);
    }

    /**
     * 加密；已经是密文则原样返回（幂等，回填脚本重复执行不会二次加密）。
     */
    public static String encryptIfNeeded(String plain, byte[] key) {
        if (plain == null || plain.isEmpty() || isEncrypted(plain)) {
            return plain;
        }
        return PREFIX + ConfigCipher.encrypt(plain, key);
    }

    /**
     * 解密；不是密文（历史明文）则原样返回。
     */
    public static String decryptIfNeeded(String value, byte[] key) {
        if (!isEncrypted(value)) {
            return value;
        }
        return ConfigCipher.decrypt(value.substring(PREFIX.length()), key);
    }

    /** 便于日志/断言：只显示前 8 个字符，避免把明文打出去。 */
    public static String preview(String value) {
        if (value == null) {
            return null;
        }
        String text = value.getBytes(StandardCharsets.UTF_8).length > 8 ? value.substring(0, 8) + "…" : value;
        return text;
    }
}
