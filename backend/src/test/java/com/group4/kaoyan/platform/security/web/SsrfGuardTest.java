package com.group4.kaoyan.platform.security.web;

import com.group4.kaoyan.common.BizException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SSRF 防护单测（安全策略第 5 条）。
 *
 * <p>用例就是攻击者真会试的那些地址：元数据服务、Redis 端口、内网段、伪协议。</p>
 */
class SsrfGuardTest {

    @Test
    void 正常外网链接放行() {
        assertEquals("https://yz.chsi.com.cn/kyzx/",
                SsrfGuard.requireSafeExternalUrl(" https://yz.chsi.com.cn/kyzx/ "));
        assertEquals("http://www.sicnu.edu.cn/news?id=1",
                SsrfGuard.requireSafeExternalUrl("http://www.sicnu.edu.cn/news?id=1"));
    }

    @Test
    void 元数据服务地址被拒绝() {
        assertThrows(BizException.class,
                () -> SsrfGuard.requireSafeExternalUrl("http://169.254.169.254/latest/meta-data/"));
    }

    @Test
    void 本机与内网地址被拒绝() {
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://127.0.0.1:6379/"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://localhost:8080/actuator"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://10.0.0.5/admin"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://192.168.1.1/"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://172.16.0.1/"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("http://[::1]:8080/"));
    }

    @Test
    void 伪协议与本地文件被拒绝() {
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("javascript:alert(1)"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("file:///etc/passwd"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("gopher://127.0.0.1:6379/_INFO"));
        assertThrows(BizException.class, () -> SsrfGuard.requireSafeExternalUrl("yz.chsi.com.cn/kyzx"));
    }

    @Test
    void 用户信息前缀不能绕过主机校验() {
        // http://good.com@127.0.0.1/ 的真实主机是 127.0.0.1
        assertThrows(BizException.class,
                () -> SsrfGuard.requireSafeExternalUrl("http://good.com@127.0.0.1/"));
    }

    @Test
    void 空链接原样返回_由上层决定是否必填() {
        assertEquals(null, SsrfGuard.requireSafeExternalUrl(null));
        assertEquals("", SsrfGuard.requireSafeExternalUrl(""));
    }

    @Test
    void 主机抽取规则() {
        assertFalse(SsrfGuard.isBlockedHost("chsi.com.cn"));
        assertTrue(SsrfGuard.isBlockedHost("LOCALHOST"));
        assertTrue(SsrfGuard.isBlockedHost("foo.localhost"));
        assertTrue(SsrfGuard.isBlockedHost("0.0.0.0"));
        assertTrue(SsrfGuard.isBlockedHost("224.0.0.1"), "组播地址也不应作为目标");
    }
}
