// [精读] 所属任务：AI 数字人（实体：user_persona_setting 表，一个用户一行）。
// [精读] 易混：voiceEnabled / autoRead 在库里是 TINYINT，实体用 Integer(1/0)，PersonaSettingsService.toVO 才转 Boolean；已删除旧的 auto_move_enabled、avatar_style 两列，对应迁移 V57。
package com.group4.kaoyan.modules.persona.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户数字人设置，对应 {@code user_persona_setting}，一个用户一条。
 *
 * <p>布尔开关在库中是 TINYINT，实体用 Integer 承接（1/0），
 * 对外 DTO 再转成 Boolean。</p>
 */
@Data
public class UserPersonaSetting implements TimedEntity {

    private Long id;

    private Long userId;

    /** SCHOLAR / GENTLE / STRICT */
    private String personaMode;

    private Integer voiceEnabled;

    private Integer autoRead;

    private BigDecimal speechRate;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}