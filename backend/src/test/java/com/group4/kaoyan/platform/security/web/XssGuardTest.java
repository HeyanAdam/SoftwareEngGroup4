package com.group4.kaoyan.platform.security.web;

import com.group4.kaoyan.modules.auth.support.AuthException;
import com.group4.kaoyan.modules.auth.support.AuthTexts;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * XSS 文本处理单测（安全策略第 5 条）。
 */
class XssGuardTest {

    @Test
    void 剥掉成对标签() {
        assertEquals("这是昵称", XssGuard.stripTags("<b>这是昵称</b>"));
    }

    @Test
    void 剥掉带属性的脚本类标签() {
        String payload = "<img src=x onerror=alert(1)>考研人";
        String cleaned = XssGuard.stripTags(payload);

        assertFalse(cleaned.contains("<"), "不能残留 <，否则浏览器会容错解析成标签");
        assertFalse(cleaned.toLowerCase().contains("onerror"));
        assertTrue(cleaned.contains("考研人"));
    }

    @Test
    void 不闭合标签的残留尖括号也会被转义() {
        // 正则匹配不到不闭合的 <img ...，但浏览器会容错解析，所以必须转义残留的 <
        String cleaned = XssGuard.stripTags("<img src=x onerror=alert(1)");

        assertFalse(cleaned.contains("<img"));
        assertTrue(cleaned.contains("&lt;"));
    }

    @Test
    void 危险协议被清除() {
        assertFalse(XssGuard.stripTags("javascript:alert(1)").contains("javascript:"));
        assertFalse(XssGuard.stripTags("DATA:text/html,<script>").toLowerCase().contains("data:"));
    }

    @Test
    void 正常中文与符号不受影响() {
        assertEquals("408 上岸！A&B", XssGuard.stripTags("408 上岸！A&B"));
        assertNull(XssGuard.stripTags(null));
    }

    @Test
    void HTML转义五个特殊字符() {
        assertEquals("&lt;a href=&quot;x&quot;&gt;&amp;&#39;",
                XssGuard.escapeHtml("<a href=\"x\">&'"));
    }

    @Test
    void 昵称入库前剥标签_且不允许只剩标签() {
        // 落地校验：注册/改资料时昵称里的标签不会原样进库
        assertEquals("x孙晔", AuthTexts.normalizeNickname("<script>x</script>孙晔", "fallback"));
        assertThrows(AuthException.class, () -> AuthTexts.normalizeNickname("<b></b>", "fallback"));
    }
}
