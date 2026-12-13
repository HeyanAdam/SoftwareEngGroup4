package com.group4.kaoyan.modules.persona.dto;

import java.math.BigDecimal;

/**
 * 数字人设置返回。契约 §4.2，字段名必须是 camelCase，布尔值不能返回 0/1。
 *
 * <p>用户从未配置过时返回默认值，不落库、不返回 404。</p>
 */
public record PersonaSettingsVO(
        String mode,
        Boolean voiceEnabled,
        Boolean autoRead,
        Boolean autoMoveEnabled,
        BigDecimal speechRate,
        String avatarStyle) {
}