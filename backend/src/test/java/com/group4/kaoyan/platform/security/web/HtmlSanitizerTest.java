package com.group4.kaoyan.platform.security.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 富文本白名单清洗的单测（安全策略第 5 条 XSS 的补充）。 */
class HtmlSanitizerTest {

    @Test
    @DisplayName("script/iframe/img 等危险标签被整段去掉，正文文字保留")
    void dropsDangerousTags() {
        String out = HtmlSanitizer.sanitize(
                "<p>正常</p><script>alert(1)</script><img src=x onerror=alert(1)><iframe src=//evil></iframe>");
        assertTrue(out.contains("<p>正常</p>"));
        assertFalse(out.contains("<script"));
        assertFalse(out.contains("<img"));
        assertFalse(out.contains("<iframe"));
        assertFalse(out.contains("onerror"));
    }

    @Test
    @DisplayName("事件属性 on* 与 style 一律不输出")
    void dropsEventAttributes() {
        String out = HtmlSanitizer.sanitize("<p onclick=\"steal()\" style=\"color:red\">x</p>");
        assertEquals("<p>x</p>", out);
    }

    @Test
    @DisplayName("href 是 javascript:/data: 时不输出该属性")
    void dropsDangerousHref() {
        assertFalse(HtmlSanitizer.sanitize("<a href=\"javascript:alert(1)\">a</a>").contains("href"));
        assertFalse(HtmlSanitizer.sanitize("<a href=\"data:text/html;base64,xx\">a</a>").contains("href"));
        // 协议相对 URL（//evil.com）也拒绝
        assertFalse(HtmlSanitizer.sanitize("<a href=\"//evil.com/x\">a</a>").contains("href"));
    }

    @Test
    @DisplayName("HTML 实体编码的 javascript: 同样被识别并拒绝")
    void dropsEncodedDangerousHref() {
        assertFalse(HtmlSanitizer.sanitize("<a href=\"java&#115;cript&#58;alert(1)\">a</a>").contains("href"));
        // 中间插空白/控制字符的老绕过手法
        assertFalse(HtmlSanitizer.sanitize("<a href=\"java\tscript:alert(1)\">a</a>").contains("href"));
    }

    @Test
    @DisplayName("正常链接保留 href，并补 rel=noopener noreferrer")
    void keepsSafeLink() {
        String out = HtmlSanitizer.sanitize("<a href=\"https://yz.chsi.com.cn\" title=\"研招网\">研招网</a>");
        assertTrue(out.contains("href=\"https://yz.chsi.com.cn\""));
        assertTrue(out.contains("title=\"研招网\""));
        assertTrue(out.contains("rel=\"noopener noreferrer\""));
    }

    @Test
    @DisplayName("站内相对路径允许保留")
    void keepsRelativePath() {
        assertTrue(HtmlSanitizer.sanitize("<a href=\"/report/schools\">择校</a>").contains("href=\"/report/schools\""));
    }

    @Test
    @DisplayName("文本区里的尖括号被转义，避免不闭合标签被浏览器容错解析")
    void escapesText() {
        String out = HtmlSanitizer.sanitize("<p>1 < 2</p>");
        assertEquals("<p>1 &lt; 2</p>", out);
    }

    @Test
    @DisplayName("null / 空串原样返回")
    void handlesEmpty() {
        assertNull(HtmlSanitizer.sanitize(null));
        assertEquals("", HtmlSanitizer.sanitize(""));
    }
}
