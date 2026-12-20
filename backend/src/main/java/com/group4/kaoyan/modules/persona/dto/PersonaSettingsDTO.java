// [精读] 所属任务：AI 数字人（DTO：PUT /persona/settings 入参）。
// [精读] 易混：全部字段可空，null 语义是“沿用当前值”；mode 注解只认大写 SCHOLAR|GENTLE|STRICT（服务端还会再 trim+upper 并校验一次）；speechRate 0.70~1.30 由注解与服务层双保险；旧的 autoMoveEnabled/avatarStyle 已在下线清理中彻底删除。
package com.group4.kaoyan.modules.persona.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Pattern;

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
        @DecimalMin(value = "0.70", message = "语速不能低于 0.70")
        @DecimalMax(value = "1.30", message = "语速不能高于 1.30")
        BigDecimal speechRate) {
}
