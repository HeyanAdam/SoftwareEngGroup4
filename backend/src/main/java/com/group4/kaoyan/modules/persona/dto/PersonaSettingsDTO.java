package com.group4.kaoyan.modules.persona.dto;

import java.math.BigDecimal;

/**
 * 保存数字人设置的入参。契约 §4.3。
 *
 * <p>字段全部可空：为空表示沿用当前值（无记录时用默认值），
 * 这样前端只提交改动项也不会把其他开关清掉。</p>
 */
public record PersonaSettingsDTO(
        String mode,
        Boolean voiceEnabled,
        Boolean autoRead,
        Boolean autoMoveEnabled,
        BigDecimal speechRate,
        String avatarStyle) {
}