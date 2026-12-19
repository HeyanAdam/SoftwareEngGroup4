package com.group4.kaoyan.platform.security.crypto;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 配置/字段加密算法本身的测试。
 *
 * <p>覆盖四个必须成立的性质：</p>
 * <ol>
 *   <li>加密再解密能还原（正确性）</li>
 *   <li>同一明文两次加密结果不同（IV 随机，防止密文可被比对）</li>
 *   <li>密文被篡改必须解密失败（GCM 认证标签生效）</li>
 *   <li>ENC() 包装的识别与解包正确</li>
 * </ol>
 */
@DisplayName("AES-GCM 加解密")
class ConfigCipherTest {

    /** 测试用固定 32 字节密钥，仅测试可见。 */
    private static final byte[] KEY = "0123456789abcdef0123456789abcdef".getBytes();

    @Test
    @DisplayName("加密后能还原，且中文/特殊字符不丢")
    void roundTrip() {
        String plain = "kaoyan123!@#中文密码";
        String cipher = ConfigCipher.encrypt(plain, KEY);
        assertEquals(plain, ConfigCipher.decrypt(cipher, KEY));
    }

    @Test
    @DisplayName("同一明文两次加密结果不同（IV 随机）")
    void randomIvProducesDifferentCipher() {
        String a = ConfigCipher.encrypt("minioadmin", KEY);
        String b = ConfigCipher.encrypt("minioadmin", KEY);
        assertNotEquals(a, b, "IV 必须随机，否则相同明文密文相同，可被撞库比对");
        assertEquals("minioadmin", ConfigCipher.decrypt(a, KEY));
        assertEquals("minioadmin", ConfigCipher.decrypt(b, KEY));
    }

    @Test
    @DisplayName("密文被篡改一位就解密失败")
    void tamperedCipherFails() {
        String cipher = ConfigCipher.encrypt("minioadmin", KEY);
        byte[] raw = Base64.getDecoder().decode(cipher);
        // 改最后一个字节（认证标签区域），模拟传输/存储被改
        raw[raw.length - 1] ^= 0x01;
        String tampered = Base64.getEncoder().encodeToString(raw);
        assertThrows(IllegalStateException.class, () -> ConfigCipher.decrypt(tampered, KEY));
    }

    @Test
    @DisplayName("密钥不对时解密失败，而不是返回垃圾")
    void wrongKeyFails() {
        String cipher = ConfigCipher.encrypt("minioadmin", KEY);
        byte[] otherKey = "ffffffffffffffffffffffffffffffff".getBytes();
        assertThrows(IllegalStateException.class, () -> ConfigCipher.decrypt(cipher, otherKey));
    }

    @Test
    @DisplayName("ENC() 包装识别与按需解密")
    void encWrapper() {
        String enc = ConfigCipher.encryptToEnc("minioadmin", KEY);
        assertTrue(enc.startsWith("ENC("));
        assertTrue(ConfigCipher.isEncrypted(enc));
        assertTrue(ConfigCipher.isEncrypted("  ENC(abc)  "), "允许前后空白");
        assertFalse(ConfigCipher.isEncrypted("minioadmin"));
        assertFalse(ConfigCipher.isEncrypted("ENC(abc"), "缺少右括号不算密文");
        assertEquals("minioadmin", ConfigCipher.decryptIfNeeded(enc, KEY));
        assertEquals("plain-text", ConfigCipher.decryptIfNeeded("plain-text", KEY));
    }

    @Test
    @DisplayName("密钥长度不是 32 字节直接拒绝")
    void rejectsWrongKeyLength() {
        assertThrows(IllegalArgumentException.class, () -> ConfigCipher.encrypt("x", new byte[16]));
        assertThrows(IllegalStateException.class, () -> SecretKeys.decodeOrNull("test", "c2hvcnQ="));
    }
}
