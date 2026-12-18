package com.group4.kaoyan.platform.security.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * 盲索引（blind index）：字段加密后仍要能"按值查库"的解决办法。
 *
 * <p><b>为什么需要它</b>：邮箱加密成随机密文后，同一个邮箱每次加密结果都不同
 * （IV 随机），数据库里没法 {@code where email = ?}，登录、注册查重、
 * 找回密码全部失效。</p>
 *
 * <p><b>做法</b>：额外存一列 {@code email_hash = HMAC-SHA256(key, lower(trim(email)))}。
 * 查询时先算同一个摘要再等值匹配。因为用了密钥，攻击者拿到数据库也没法
 * 靠彩虹表反推邮箱（这比直接 SHA256 强，未加盐的 SHA256 对邮箱这种低熵值很容易被穷举）。</p>
 *
 * <p><b>代价</b>：摘要相同即邮箱相同，会泄露"两个账号是不是同一邮箱"。
 * 对本项目（普通教学系统）可接受，答辩时如实说明这个取舍。</p>
 */
public final class EmailBlindIndex {

    private static final String ALGORITHM = "HmacSHA256";

    private EmailBlindIndex() {
    }

    /**
     * 计算邮箱盲索引：统一小写去空格后再 HMAC，避免 A@x.com 与 a@x.com 查不到同一条。
     *
     * @return 64 位十六进制字符串；email 为空返回 null
     */
    public static String of(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return hmacHex(normalize(email), FieldCryptoKeyHolder.requireBlindIndexKey());
    }

    /** 与 {@code AuthTexts.normalizeEmail} 保持同样的规范化口径。 */
    public static String normalize(String email) {
        return email.trim().toLowerCase();
    }

    private static String hmacHex(String value, byte[] key) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            byte[] digest = mac.doFinal(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("计算邮箱盲索引失败", e);
        }
    }
}
