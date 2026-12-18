package com.group4.kaoyan.platform.security.crypto;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 全项目统一的对称加解密实现：<b>AES-256-GCM</b>。
 *
 * <p>为什么选 GCM 而不是 CBC：GCM 自带完整性校验（认证标签），
 * 密文被篡改一位就会解密失败；CBC 只保证保密性，还需要额外 MAC 防篡改，
 * 容易写成"看着加密了其实可被篡改"。</p>
 *
 * <p>密文结构：{@code Base64(IV(12字节) || 密文 || 认证标签(16字节))}，
 * IV 每次随机生成并随密文一起存，不需要单独管理。</p>
 *
 * <p>配置里用 {@code ENC(...)} 包装表示"这个值是密文"，例如：</p>
 * <pre>
 * spring:
 *   datasource:
 *     password: ENC(xxxxxxxx)
 * </pre>
 */
public final class ConfigCipher {

    /** 配置密文的外层包装前缀/后缀。 */
    public static final String ENC_PREFIX = "ENC(";
    public static final String ENC_SUFFIX = ")";

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final String ALGORITHM = "AES";
    /** GCM 推荐 12 字节 IV。 */
    private static final int IV_BYTES = 12;
    /** 认证标签 128 位。 */
    private static final int TAG_BITS = 128;

    private static final SecureRandom RANDOM = new SecureRandom();

    private ConfigCipher() {
    }

    /**
     * 判断一个配置值是否是 {@code ENC(...)} 包装的密文。
     */
    public static boolean isEncrypted(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.startsWith(ENC_PREFIX) && trimmed.endsWith(ENC_SUFFIX);
    }

    /**
     * 加密并返回 {@code ENC(...)} 包装后的字符串，供写配置文件时直接粘贴。
     */
    public static String encryptToEnc(String plain, byte[] key) {
        return ENC_PREFIX + encrypt(plain, key) + ENC_SUFFIX;
    }

    /**
     * 加密为 Base64（不含 ENC 包装）。
     */
    public static String encrypt(String plain, byte[] key) {
        if (plain == null) {
            return null;
        }
        checkKey(key);
        try {
            byte[] iv = new byte[IV_BYTES];
            RANDOM.nextBytes(iv);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, ALGORITHM),
                    new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));

            // 拼接 IV + 密文，方便随密文一起存储
            ByteArrayOutputStream out = new ByteArrayOutputStream(iv.length + cipherText.length);
            out.write(iv);
            out.write(cipherText);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("加密失败", e);
        }
    }

    /**
     * 解密 Base64 密文（不含 ENC 包装）。
     *
     * <p>签名算法或密钥不匹配时抛 {@link IllegalStateException}，
     * 不返回"解密失败的原值"——宁可启动失败，也不能把密文当明文用。</p>
     */
    public static String decrypt(String base64, byte[] key) {
        if (base64 == null) {
            return null;
        }
        checkKey(key);
        try {
            byte[] all = Base64.getDecoder().decode(base64.trim());
            if (all.length <= IV_BYTES) {
                throw new IllegalArgumentException("密文长度不足");
            }
            byte[] iv = new byte[IV_BYTES];
            byte[] cipherText = new byte[all.length - IV_BYTES];
            System.arraycopy(all, 0, iv, 0, IV_BYTES);
            System.arraycopy(all, IV_BYTES, cipherText, 0, cipherText.length);

            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, ALGORITHM),
                    new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IllegalStateException("解密失败：密钥不匹配或密文被篡改", e);
        }
    }

    /**
     * 便捷方法：值是 {@code ENC(...)} 就解密，否则原样返回。
     *
     * <p>这样同一份配置里明文和密文可以共存（dev 用明文、prod 用密文），
     * 迁移期不需要一次性把所有配置改掉。</p>
     */
    public static String decryptIfNeeded(String value, byte[] key) {
        if (!isEncrypted(value)) {
            return value;
        }
        String inner = value.trim();
        inner = inner.substring(ENC_PREFIX.length(), inner.length() - ENC_SUFFIX.length());
        return decrypt(inner, key);
    }

    private static void checkKey(byte[] key) {
        if (key == null || key.length != SecretKeys.KEY_BYTES) {
            throw new IllegalArgumentException("AES-256 需要 32 字节密钥");
        }
    }
}
