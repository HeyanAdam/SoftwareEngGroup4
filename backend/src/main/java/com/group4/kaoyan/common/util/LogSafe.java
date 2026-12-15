package com.group4.kaoyan.common.util;

/**
 * 日志安全工具。
 *
 * <p>安全修复（2026-12-14）：SpotBugs + find-sec-bugs 的 CRLF_INJECTION_LOGS 规则
 * 在本项目报了 199 处——都是把用户可控字段（账号、关键词、文件名、IP）直接塞进日志。
 * 攻击者构造 {@code 用户名\r\n2026-01-01 INFO 登录成功} 就能在日志里伪造一条记录，
 * 干扰审计与排障。</p>
 *
 * <p>这里统一提供 {@link #of(Object)}：剔除 CR/LF/TAB 与所有 ISO 控制字符，
 * 并截断到 200 字符，保证一条日志永远只占一行。</p>
 */
public final class LogSafe {

    private static final int MAX_LEN = 200;

    private LogSafe() {
    }

    public static String of(Object value) {
        if (value == null) {
            return "null";
        }
        String raw = String.valueOf(value);
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), MAX_LEN));
        for (int i = 0; i < raw.length() && sb.length() < MAX_LEN; i++) {
            char c = raw.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t' || Character.isISOControl(c)) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }
}