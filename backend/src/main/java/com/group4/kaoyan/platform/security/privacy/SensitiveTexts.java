package com.group4.kaoyan.platform.security.privacy;

import java.util.regex.Pattern;

/**
 * 敏感文本脱敏（安全策略第 2 条的补充：不需要还原、只用于展示/审计的字段）。
 *
 * <p><b>为什么有的字段加密、有的字段脱敏</b>：</p>
 * <ul>
 *   <li>要能还原（用户邮箱，找回密码要发信）→ 加密存储；</li>
 *   <li>只需要"能看出是谁"（登录日志里的账号）→ 脱敏存储，直接不落明文，成本更低。</li>
 * </ul>
 *
 * <p>两者合起来才算"数据库里没有可被直接读取的敏感个人信息"。</p>
 */
public final class SensitiveTexts {

    /** 需要整值抹掉的字段名。 */
    private static final Pattern SECRET_FIELD = Pattern.compile(
            "(\"(?:password|passwordHash|newPassword|confirmPassword|oldPassword|token|accessToken|refreshToken"
                    + "|secret|secretKey|privateKey|publicKey)\"\\s*:\\s*)\"[^\"]*\"",
            Pattern.CASE_INSENSITIVE);

    /** 邮箱：首字符 + *** + @域名。 */
    private static final Pattern EMAIL = Pattern.compile(
            "([A-Za-z0-9])[A-Za-z0-9._%+-]*@([A-Za-z0-9.-]+\\.[A-Za-z]{2,})");

    /** 手机号：前 3 后 2，前后不能紧邻数字（避免把长数字串截错）。 */
    private static final Pattern PHONE = Pattern.compile(
            "(?<!\\d)(1[3-9]\\d)\\d{6}(\\d{2})(?!\\d)");

    private SensitiveTexts() {
    }

    /**
     * 账号脱敏：邮箱保留首字符和域名，手机号保留前 3 后 2，其它账号保留前 2 位。
     *
     * <p>例：{@code student@example.com → s***@example.com}、
     * {@code 13800138000 → 138***00}、{@code student_demo → st***}</p>
     */
    public static String maskAccount(String account) {
        if (account == null || account.isBlank()) {
            return account;
        }
        String text = account.trim();
        int at = text.indexOf('@');
        if (at > 0) {
            // 邮箱：只露首字母，域名保留（域名本身不是个人信息）
            return text.charAt(0) + "***" + text.substring(at);
        }
        if (text.length() >= 11 && text.chars().allMatch(Character::isDigit)) {
            // 手机号
            return text.substring(0, 3) + "***" + text.substring(text.length() - 2);
        }
        if (text.length() <= 2) {
            return text.charAt(0) + "***";
        }
        // 普通账号：露前 2 位，长度越长露得越多没有意义，统一 2 位
        return text.substring(0, 2) + "***";
    }

    /**
     * 审计/日志里的 JSON 摘要脱敏（安全策略第 2 条的延伸）。
     *
     * <p><b>为什么需要它</b>：操作审计会把接口返回体摘要写进 {@code sys_audit_log.after_json}。
     * 如果那个接口返回了用户邮箱、手机号、token，敏感数据就等于**绕过了字段加密**
     * 从审计表里泄露了。所以入库前统一过一遍这里。</p>
     *
     * <p>处理三类：密码/令牌类字段整值替换成 {@code "***"}；邮箱按 {@link #maskAccount} 规则；
     * 手机号保留前 3 后 2。</p>
     */
    public static String maskJson(String json) {
        if (json == null || json.isEmpty()) {
            return json;
        }
        // 1. 敏感字段整体替换（值里可能有任何字符，所以直接吞掉字符串值）
        String masked = SECRET_FIELD.matcher(json).replaceAll("$1\"***\"");
        // 2. 邮箱：保留首字符与域名
        masked = EMAIL.matcher(masked).replaceAll("$1***@$2");
        // 3. 手机号：保留前 3 后 2
        masked = PHONE.matcher(masked).replaceAll("$1***$2");
        return masked;
    }
}
