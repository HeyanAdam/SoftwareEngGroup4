package com.group4.kaoyan.platform.security.web;

import com.group4.kaoyan.common.BizException;

import java.net.InetAddress;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * SSRF 防护（安全策略第 5 条）。
 *
 * <p><b>SSRF 是什么</b>：服务端按用户给的 URL 去发请求，攻击者借这台"内网里的服务器"
 * 访问它本不该访问的东西——{@code http://127.0.0.1:6379} 打 Redis、
 * {@code http://169.254.169.254/latest/meta-data/} 偷云主机临时密钥、
 * 扫内网 {@code 192.168.x.x} 管理后台。</p>
 *
 * <p><b>本项目的现状</b>：真正发外部 HTTP 的只有 LLM/embedding/vision 客户端，
 * 地址全部来自配置文件，用户无法控制，所以目前没有 SSRF 入口。
 * 但只要以后加"资讯抓取""链接预览""图片下载转存"就会立刻出现，
 * 所以这里先把校验能力做成工具，并在"用户填外部链接"的地方就用上。</p>
 *
 * <p><b>用法</b>：任何"用户可控 URL → 服务端请求"的代码路径，发请求前必须先调
 * {@link #requireSafeExternalUrl(String)}。</p>
 */
public final class SsrfGuard {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https");

    /** 云厂商元数据服务地址：即使走 link-local 也要单独点名，方便讲清楚风险。 */
    private static final Set<String> BLOCKED_HOSTS = Set.of(
            "169.254.169.254",
            "metadata.google.internal",
            "metadata",
            "localhost");

    /** IP 字面量判断：只有确认是 IP 才做地址解析，避免依赖 DNS（也避免 DNS 重绑定绕过）。 */
    private static final Pattern IPV4 = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-fA-F:]+$");

    private SsrfGuard() {
    }

    /**
     * 校验用户提交的外部链接，非法直接抛 400。
     *
     * @return 去掉首尾空格后的原值（不改写，避免破坏签名/分享链接）
     */
    public static String requireSafeExternalUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return raw;
        }
        String url = raw.trim();

        // 1. 协议：只允许 http/https，挡掉 javascript:/data:/file:/gopher:
        int schemeEnd = url.indexOf("://");
        if (schemeEnd <= 0) {
            throw new BizException(400, "链接格式不正确，必须以 http:// 或 https:// 开头");
        }
        String scheme = url.substring(0, schemeEnd).toLowerCase(Locale.ROOT);
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            throw new BizException(400, "不支持的链接协议：" + scheme);
        }

        // 2. 主机：挡掉环回、内网、链路本地
        String host = extractHost(url.substring(schemeEnd + 3));
        if (host.isEmpty()) {
            throw new BizException(400, "链接缺少主机名");
        }
        if (isBlockedHost(host)) {
            throw new BizException(400, "不允许使用内网或本机地址");
        }
        return url;
    }

    /** 抽取 host：去掉 userinfo、端口、路径；IPv6 的方括号也一并去掉。 */
    static String extractHost(String authorityAndPath) {
        String authority = authorityAndPath;
        int slash = authority.indexOf('/');
        if (slash >= 0) {
            authority = authority.substring(0, slash);
        }
        int question = authority.indexOf('?');
        if (question >= 0) {
            authority = authority.substring(0, question);
        }
        int hash = authority.indexOf('#');
        if (hash >= 0) {
            authority = authority.substring(0, hash);
        }
        // 形如 user:pass@host（也用于绕过检测的常见写法）
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        if (authority.startsWith("[")) {
            int close = authority.indexOf(']');
            return close > 0 ? authority.substring(1, close) : authority;
        }
        int colon = authority.lastIndexOf(':');
        if (colon >= 0) {
            authority = authority.substring(0, colon);
        }
        return authority.toLowerCase(Locale.ROOT);
    }

    /** 是否是内网/本机/元数据地址。 */
    public static boolean isBlockedHost(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }
        String value = host.toLowerCase(Locale.ROOT);
        if (BLOCKED_HOSTS.contains(value) || value.endsWith(".localhost")) {
            return true;
        }
        if (!IPV4.matcher(value).matches() && !(value.contains(":") && IPV6.matcher(value).matches())) {
            // 普通域名：不做 DNS 解析（解析会在保存链接时阻塞，也挡不住 DNS 重绑定）。
            // 真正发起请求前如果要更严格，应在发送处再校验一次解析出的 IP。
            return false;
        }
        try {
            InetAddress address = InetAddress.getByName(value);
            return address.isAnyLocalAddress()      // 0.0.0.0
                    || address.isLoopbackAddress()  // 127.0.0.0/8、::1
                    || address.isSiteLocalAddress() // 10/8、172.16/12、192.168/16
                    || address.isLinkLocalAddress() // 169.254/16、fe80::/10
                    || address.isMulticastAddress();
        } catch (Exception e) {
            // 解析不了的 IP 字面量一律按不安全处理
            return true;
        }
    }
}
