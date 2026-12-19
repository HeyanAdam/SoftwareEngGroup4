package com.group4.kaoyan.modules.persona.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 保存数字人设置的入参。契约 §4.3。
 *
 * <p>字段全部可空：为空表示沿用当前值（无记录时用默认值），
 * 这样前端只提交改动项也不会把其他开关清掉。</p>
 */
public record PersonaSettingsDTO(
        @Pattern(regexp = "SCHOLAR|GENTLE|STRICT", message = "数字人模式不合法")
        String mode,
        Boolean voiceEnabled,
        Boolean autoRead,
        Boolean autoMoveEnabled,
        @DecimalMin(value = "0.70", message = "语速不能低于 0.70")
        @DecimalMax(value = "1.30", message = "语速不能高于 1.30")
        BigDecimal speechRate,
        @Size(max = 64, message = "形象样式不能超过 64 位")
        String avatarStyle) {
}
