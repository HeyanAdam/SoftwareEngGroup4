package com.group4.kaoyan.platform.security.privacy;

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
}
