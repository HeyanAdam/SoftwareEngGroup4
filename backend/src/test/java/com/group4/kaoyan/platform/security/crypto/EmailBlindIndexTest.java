package com.group4.kaoyan.platform.security.crypto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 邮箱盲索引单测（安全策略第 2 条）。
 *
 * <p>盲索引是"加密后还能按邮箱查库"的唯一手段，一旦规范化口径不一致，
 * 就会出现"注册提示已存在、登录却查不到"的线上事故，所以这里把边界钉死。</p>
 */
class EmailBlindIndexTest {

    @org.junit.jupiter.api.BeforeAll
    static void setUp() {
        com.group4.kaoyan.platform.security.TestKeyBootstrap.init();
    }


    @Test
    void 大小写和首尾空格归一化为同一个索引() {
        String a = EmailBlindIndex.of("Student@Example.com");
        String b = EmailBlindIndex.of("  student@example.com  ");

        assertEquals(a, b, "邮箱不区分大小写，盲索引必须先小写去空格");
    }

    @Test
    void 不同邮箱得到不同索引() {
        assertNotEquals(EmailBlindIndex.of("a@example.com"), EmailBlindIndex.of("b@example.com"));
    }

    @Test
    void 索引是64位十六进制且不含明文() {
        String index = EmailBlindIndex.of("a@example.com");

        assertEquals(64, index.length(), "SHA-256 摘要应为 64 个十六进制字符");
        assertEquals(index.toLowerCase(), index);
        assertFalse(index.contains("example"));
    }

    @Test
    void 空邮箱返回null() {
        assertNull(EmailBlindIndex.of(null));
        assertNull(EmailBlindIndex.of("   "));
    }
}
