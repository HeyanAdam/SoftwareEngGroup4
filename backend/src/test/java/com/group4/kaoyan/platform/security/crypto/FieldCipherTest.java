package com.group4.kaoyan.platform.security.crypto;

import com.group4.kaoyan.platform.security.TestKeyBootstrap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据库字段加密单测（安全策略第 2 条）。
 */
class FieldCipherTest {

    private static final byte[] KEY = TestKeyBootstrap.DB_KEY;

    @Test
    void 加密后带版本前缀且可还原() {
        String cipher = FieldCipher.encryptIfNeeded("student@example.com", KEY);

        assertTrue(cipher.startsWith(FieldCipher.PREFIX), "密文必须带 enc:v1: 前缀，便于识别历史明文");
        assertFalse(cipher.contains("student@example.com"), "密文里不能出现明文");
        assertEquals("student@example.com", FieldCipher.decryptIfNeeded(cipher, KEY));
    }

    @Test
    void 同一明文两次加密结果不同() {
        String a = FieldCipher.encryptIfNeeded("a@b.com", KEY);
        String b = FieldCipher.encryptIfNeeded("a@b.com", KEY);

        // IV 随机：这正是必须配盲索引的原因，密文不能直接用来等值查询
        assertFalse(a.equals(b));
        assertEquals("a@b.com", FieldCipher.decryptIfNeeded(a, KEY));
        assertEquals("a@b.com", FieldCipher.decryptIfNeeded(b, KEY));
    }

    @Test
    void 回填重复执行不会二次加密() {
        String once = FieldCipher.encryptIfNeeded("a@b.com", KEY);
        String twice = FieldCipher.encryptIfNeeded(once, KEY);

        assertEquals(once, twice, "已是密文应原样返回，否则回填脚本一跑就会套娃");
    }

    @Test
    void 历史明文原样读取() {
        // 上线前的存量数据没有前缀，必须原样返回，否则老用户查出来是乱码
        assertEquals("legacy@example.com", FieldCipher.decryptIfNeeded("legacy@example.com", KEY));
    }

    @Test
    void 空值不处理() {
        assertNull(FieldCipher.encryptIfNeeded(null, KEY));
        assertEquals("", FieldCipher.encryptIfNeeded("", KEY));
        assertNull(FieldCipher.decryptIfNeeded(null, KEY));
    }

    @Test
    void 用错密钥解不开() {
        String cipher = FieldCipher.encryptIfNeeded("a@b.com", KEY);
        byte[] wrongKey = "ffffffffffffffffffffffffffffffff".getBytes();

        assertThrows(RuntimeException.class, () -> FieldCipher.decryptIfNeeded(cipher, wrongKey));
    }
}
