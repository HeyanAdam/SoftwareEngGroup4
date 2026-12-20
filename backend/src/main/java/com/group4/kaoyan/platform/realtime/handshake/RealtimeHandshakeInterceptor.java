package com.group4.kaoyan.platform.realtime.handshake;

import com.group4.kaoyan.common.security.AccountStatusGuard;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.RbacSnapshotCache;
import com.group4.kaoyan.platform.realtime.config.RealtimeProperties;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeErrorCode;
import com.group4.kaoyan.platform.realtime.protocol.RealtimeProtocol;
import com.group4.kaoyan.platform.realtime.session.RealtimeSessionAttributes;
import com.group4.kaoyan.platform.realtime.ticket.RealtimeTicket;
import com.group4.kaoyan.platform.realtime.ticket.RealtimeTicketService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URI;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 握手鉴权（B-1 第 4、5 步）：连接建立的<b>唯一</b>入口关卡。
 *
 * <p>校验顺序：</p>
 * <ol>
 *   <li>URL 里必须带 {@code ?ticket=xxx}，且票据能成功消费（一次性，取出来即删）；</li>
 *   <li>Origin 必须在白名单里（防止别的站点拿用户浏览器偷偷建连）；</li>
 *   <li>账号状态正常（复用 {@link AccountStatusGuard}，被禁用直接拒绝）；</li>
 *   <li>拥有 {@code chat:send} 权限（复用 {@link RbacSnapshotCache} 快照，不额外查库）。</li>
 * </ol>
 *
 * <p>失败时一律用 HTTP 状态码拒绝握手（WebSocket 还没建立，发不了关闭帧），
 * 并在响应头 {@code X-Realtime-Error} 里放错误码，方便前端/测试工具排查。</p>
 *
 * <p>票据原文不写日志、不进 attributes，消费完就丢；attributes 里只放 userId 和通道。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RealtimeHandshakeInterceptor implements HandshakeInterceptor {

    private final RealtimeTicketService ticketService;
    private final AccountStatusGuard accountStatusGuard;
    private final RbacSnapshotCache rbacSnapshotCache;
    private final RealtimeProperties properties;

    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9.]+$|^[0-9a-fA-F:]+$");
    private static final String LOCAL_HOST_NAME = resolveLocalHostName();

    private static String resolveLocalHostName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request,
                                   ServerHttpResponse response,
                                   WebSocketHandler wsHandler,
                                   Map<String, Object> attributes) {
        String ticket = queryParam(request, "ticket");
        Optional<RealtimeTicket> consumed = ticketService.consume(ticket);
        if (consumed.isEmpty()) {
            // 不区分"不存在/过期/重复使用"，统一回 401，避免泄露票据是否存在
            return reject(response, HttpStatus.UNAUTHORIZED, RealtimeErrorCode.UNAUTHORIZED);
        }

        RealtimeTicket payload = consumed.get();
        String origin = request.getHeaders().getOrigin();
        if (!originAllowed(origin, request.getHeaders().getFirst("X-Forwarded-Host"))) {
            log.warn("用户 {} 的 WebSocket 握手 Origin 不合法：{}", payload.userId(), origin);
            return reject(response, HttpStatus.FORBIDDEN, RealtimeErrorCode.FORBIDDEN);
        }

        try {
            accountStatusGuard.ensureActive(payload.userId());
        } catch (RuntimeException e) {
            log.info("用户 {} 账号状态异常，拒绝 WebSocket 握手：{}", payload.userId(), e.getMessage());
            return reject(response, HttpStatus.FORBIDDEN, RealtimeErrorCode.FORBIDDEN);
        }

        if (!payload.allowedChannels().contains(RealtimeProtocol.CHANNEL_CHAT)) {
            log.warn("用户 {} 的票据没有 chat 通道权限", payload.userId());
            return reject(response, HttpStatus.FORBIDDEN, RealtimeErrorCode.FORBIDDEN);
        }
        if (!rbacSnapshotCache.get(payload.userId()).permissions().contains(PermissionConstants.CHAT_SEND)) {
            log.info("用户 {} 缺少 chat:send 权限，拒绝 WebSocket 握手", payload.userId());
            return reject(response, HttpStatus.FORBIDDEN, RealtimeErrorCode.FORBIDDEN);
        }

        attributes.put(RealtimeSessionAttributes.USER_ID, payload.userId());
        attributes.put(RealtimeSessionAttributes.CHANNELS, payload.allowedChannels());
        attributes.put(RealtimeSessionAttributes.CONNECTED_AT, System.currentTimeMillis());
        log.info("用户 {} 通过票据鉴权，允许建立 WebSocket 连接", payload.userId());
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // 无需处理：登记连接在 RealtimeChatHandler.afterConnectionEstablished 里做
    }

    /**
     * Origin 白名单判断：允许配置 {@code http://localhost:*} 这种端口通配；
     * 没有 Origin 头（Postman / 自动化测试客户端）视为合法，浏览器请求则必须匹配。
     * Origin 的主机就是本机自己的地址时直接放行，局域网用户用 IP 访问、
     * 本机换 IP 之后都不必再改白名单。
     */
    boolean originAllowed(String origin) {
        return originAllowed(origin, null);
    }

    /**
     * 反向代理场景：浏览器访问的是代理地址，后端本机永远匹配不上，
     * 所以先看 Origin 的 host:port 是否等于代理透传过来的 {@code X-Forwarded-Host}。
     * 浏览器不会让脚本伪造 Host，外部站点拿不到这条路径；没有代理时该头为空，规则不生效。
     */
    boolean originAllowed(String origin, String forwardedHost) {
        if (origin == null || origin.isBlank()) {
            return true;
        }
        String target = stripTrailingSlash(origin.trim());
        if (matchesForwardedHost(target, forwardedHost)) {
            return true;
        }
        if (servedByThisMachine(target)) {
            return true;
        }
        List<String> allowed = properties.getAllowedOrigins();
        if (allowed == null || allowed.isEmpty()) {
            return false;
        }
        for (String candidate : allowed) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            String pattern = stripTrailingSlash(candidate.trim());
            if ("*".equals(pattern)) {
                return true;
            }
            if (pattern.equalsIgnoreCase(target)) {
                return true;
            }
            // 形如 http://localhost:*：去掉 * 后按前缀匹配端口
            if (pattern.endsWith(":*")
                    && target.toLowerCase().startsWith(pattern.substring(0, pattern.length() - 1).toLowerCase())) {
                return true;
            }
        }
        return false;
    }

    /** Origin 的 host:port 是否就是代理转发时声明的对外 host:port；端口缺省时按协议默认端口比较。 */
    private boolean matchesForwardedHost(String origin, String forwardedHost) {
        if (forwardedHost == null || forwardedHost.isBlank()) {
            return false;
        }
        String declared = forwardedHost.split(",")[0].trim();
        if (declared.isEmpty()) {
            return false;
        }
        try {
            URI uri = URI.create(origin);
            String originHost = uri.getHost();
            if (originHost == null || originHost.isBlank()) {
                return false;
            }
            int originPort = uri.getPort() > 0 ? uri.getPort() : defaultPort(uri.getScheme());
            String declaredHost = declared;
            int declaredPort = -1;
            int separator = declared.lastIndexOf(':');
            if (separator > 0 && declared.indexOf(']') < separator) {
                declaredHost = declared.substring(0, separator);
                declaredPort = Integer.parseInt(declared.substring(separator + 1));
            }
            if (declaredHost.startsWith("[") && declaredHost.endsWith("]")) {
                declaredHost = declaredHost.substring(1, declaredHost.length() - 1);
            }
            if (!declaredHost.equalsIgnoreCase(originHost)) {
                return false;
            }
            return declaredPort < 0 || declaredPort == originPort;
        } catch (Exception e) {
            return false;
        }
    }

    private int defaultPort(String scheme) {
        if ("https".equalsIgnoreCase(scheme)) {
            return 443;
        }
        return 80;
    }

    /** Origin 的主机是不是本机（回环、主机名、任一网卡地址）且端口就是对外页面端口。只解析字面 IP，避免被外部域名拖慢握手。 */
    private boolean servedByThisMachine(String origin) {
        int publicPort = properties.getPublicPort();
        if (publicPort <= 0) {
            return false;
        }
        try {
            URI uri = URI.create(origin);
            if (uri.getPort() != publicPort) {
                return false;
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                return false;
            }
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            if (host.equalsIgnoreCase("localhost") || host.equalsIgnoreCase(LOCAL_HOST_NAME)) {
                return true;
            }
            if (!IP_LITERAL.matcher(host).matches()) {
                return false;
            }
            InetAddress address = InetAddress.getByName(host);
            if (address.isLoopbackAddress() || address.isAnyLocalAddress()) {
                return true;
            }
            Enumeration<NetworkInterface> nics = NetworkInterface.getNetworkInterfaces();
            while (nics != null && nics.hasMoreElements()) {
                Enumeration<InetAddress> addresses = nics.nextElement().getInetAddresses();
                while (addresses.hasMoreElements()) {
                    if (addresses.nextElement().equals(address)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    private String queryParam(ServerHttpRequest request, String name) {
        try {
            return UriComponentsBuilder.fromUri(request.getURI()).build()
                    .getQueryParams().getFirst(name);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private boolean reject(ServerHttpResponse response, HttpStatus status, RealtimeErrorCode error) {
        response.setStatusCode(status);
        response.getHeaders().add("X-Realtime-Error", error.name());
        return false;
    }

    private String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
