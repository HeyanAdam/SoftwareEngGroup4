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

    private Integer autoMoveEnabled;

    private BigDecimal speechRate;

    /** MVP 只允许 DEFAULT */
    private String avatarStyle;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}