package com.group4.kaoyan.modules.auth.support;

import cn.dev33.satoken.SaManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JWT 签发与校验（R4：登录令牌使用 JWT 生成，HS256 签名）。
 *
 * <p>登录成功后在 Sa-Token 登录会话之上签发一枚自包含 JWT：
 * payload 携带 {@code sub / username / roles / permissions / iat / exp}，
 * 三段式 {@code header.payload.signature}，签名算法 HMAC-SHA256。</p>
 *
 * <p>本类不引入第三方 JWT 库，签名与 Base64URL 编码均由 JDK 原生 API 完成。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JwtTokenService {

    private static final String ALGORITHM = "HmacSHA256";
    private static final String BEARER_PREFIX = "Bearer ";

    private final ObjectMapper objectMapper;

    /** JWT 签名密钥：生产必须通过环境变量 KAOYAN_JWT_SECRET 注入，默认值仅限本地演示。 */
    @Value("${kaoyan.security.jwt-secret:kaoyan-dev-secret-change-me}")
    private String secret;

    /**
     * 签发 JWT。
     *
     * @param userId      用户主键
     * @param username    账号
     * @param roles       角色码列表
     * @param permissions 权限码列表
     * @return 三段式 JWT 字符串
     */
    public String issue(Long userId, String username, List<String> roles, List<String> permissions) {
        long ttlSeconds = SaManager.getConfig().getTimeout();
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttlSeconds < 0 ? 7200 : ttlSeconds);

        Map<String, Object> header = new HashMap<>();
        header.put("alg", "HS256");
        header.put("typ", "JWT");

        Map<String, Object> payload = new HashMap<>();
        payload.put("sub", String.valueOf(userId));
        payload.put("username", username);
        payload.put("roles", roles == null ? List.of() : roles);
        payload.put("permissions", permissions == null ? List.of() : permissions);
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", exp.getEpochSecond());

        String headerB64 = base64Url(json(header));
        String payloadB64 = base64Url(json(payload));
        String signingInput = headerB64 + "." + payloadB64;
        String signature = sign(signingInput);
        return signingInput + "." + signature;
    }

    /**
     * 解析并校验 JWT：校验签名一致性与过期时间。
     *
     * @param token Bearer 头或裸 JWT
     * @return 解析后的声明；签名非法 / 过期 / 格式错误时返回 {@link Claims#EMPTY}
     */
    public Claims parse(String token) {
        if (token == null || token.isBlank()) {
            return Claims.EMPTY;
        }
        String raw = token.startsWith(BEARER_PREFIX) ? token.substring(BEARER_PREFIX.length()) : token;
        String[] parts = raw.split("\\.");
        if (parts.length != 3) {
            return Claims.EMPTY;
        }
        String signingInput = parts[0] + "." + parts[1];
        String expected = sign(signingInput);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8))) {
            return Claims.EMPTY;
        }
        try {
            Map<?, ?> payload = objectMapper.readValue(decodeBase64Url(parts[1]), Map.class);
            Object expObj = payload.get("exp");
            long exp = expObj == null ? 0L : Long.parseLong(expObj.toString());
            if (exp < Instant.now().getEpochSecond()) {
                return Claims.EMPTY;
            }
            Object sub = payload.get("sub");
            Long userId = sub == null ? null : Long.valueOf(sub.toString());
            Object usernameValue = payload.get("username");
            String username = usernameValue == null ? null : usernameValue.toString();
            List<String> roles = toStringList(payload.get("roles"));
            List<String> permissions = toStringList(payload.get("permissions"));
            return new Claims(userId, username, roles, permissions);
        } catch (Exception e) {
            log.warn("JWT 解析失败：{}", e.getMessage());
            return Claims.EMPTY;
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return (List<String>) list;
        }
        return List.of();
    }

    private String sign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] signature = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        } catch (Exception e) {
            throw new IllegalStateException("JWT 签名失败", e);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("JWT 序列化失败", e);
        }
    }

    private String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private String decodeBase64Url(String b64) {
        return new String(Base64.getUrlDecoder().decode(b64), StandardCharsets.UTF_8);
    }

    /**
     * JWT 声明。
     *
     * @param userId      用户主键
     * @param username    账号
     * @param roles       角色码
     * @param permissions 权限码
     */
    public record Claims(Long userId, String username, List<String> roles, List<String> permissions) {

        public static final Claims EMPTY = new Claims(null, null, List.of(), List.of());
    }
}
