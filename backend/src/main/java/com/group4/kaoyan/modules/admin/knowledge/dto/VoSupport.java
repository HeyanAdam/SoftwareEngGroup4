package com.group4.kaoyan.modules.admin.knowledge.dto;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 管理端 VO 公共格式化工具。
 *
 * <p>契约 5.4 要求 API 返回 ISO 8601 并带 {@code +08:00}，项目现有实体直接返回
 * {@link LocalDateTime} 会丢时区，所以管理端 DTO 一律输出格式化后的字符串。</p>
 */
public final class VoSupport {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private static final DateTimeFormatter ISO =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX");

    private VoSupport() {
    }

    public static String iso(LocalDateTime time) {
        return time == null ? null : time.atZone(ZONE).format(ISO);
    }
}
