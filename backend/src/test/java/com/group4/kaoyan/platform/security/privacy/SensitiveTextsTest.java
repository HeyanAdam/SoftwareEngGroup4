package com.group4.kaoyan.platform.security.privacy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 脱敏规则单测（安全策略第 2 条补充）。
 */
class SensitiveTextsTest {

    @Test
    void 邮箱保留首字符与域名() {
        assertEquals("s***@example.com", SensitiveTexts.maskAccount("student@example.com"));
        // 大写邮箱同样处理，不因大小写产生不同脱敏结果
        assertEquals("S***@Example.com", SensitiveTexts.maskAccount("Student@Example.com"));
    }

    @Test
    void 手机号保留前三后二() {
        assertEquals("138***00", SensitiveTexts.maskAccount("13800138000"));
    }

    @Test
    void 普通账号保留前两位() {
        assertEquals("st***", SensitiveTexts.maskAccount("student_demo"));
        assertEquals("a***", SensitiveTexts.maskAccount("a"));
    }

    @Test
    void 空值原样返回() {
        assertEquals(null, SensitiveTexts.maskAccount(null));
        assertEquals("", SensitiveTexts.maskAccount(""));
    }

    @Test
    void 审计JSON里的密码与令牌整值抹掉() {
        String json = "{\"username\":\"student_demo\",\"password\":\"Abc@123456\","
                + "\"accessToken\":\"eyJhbGciOi\"}";
        String masked = SensitiveTexts.maskJson(json);
        // 用户名这类非敏感字段不动
        assertEquals(true, masked.contains("student_demo"));
        assertEquals(false, masked.contains("Abc@123456"));
        assertEquals(false, masked.contains("eyJhbGciOi"));
        assertEquals(true, masked.contains("\"password\":\"***\""));
    }

    @Test
    void 审计JSON里的邮箱和手机号脱敏() {
        String json = "{\"email\":\"student@example.com\",\"phone\":\"13800138000\"}";
        String masked = SensitiveTexts.maskJson(json);
        assertEquals(true, masked.contains("s***@example.com"));
        assertEquals(true, masked.contains("138***00"));
        assertEquals(false, masked.contains("student@example.com"));
    }

    @Test
    void 已脱敏的文本重复处理不出错() {
        // 审计可能对同一段文本处理两次（比如查询时又过一次），必须幂等
        String once = SensitiveTexts.maskJson("{\"email\":\"s***@example.com\"}");
        assertEquals(once, SensitiveTexts.maskJson(once));
    }
}
