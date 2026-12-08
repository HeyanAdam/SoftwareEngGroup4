package com.group4.kaoyan.modules.persona.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 数字人配置 (persona_setting)。一个用户一行，无配置时按默认值兜底返回，不预插行。
 *
 * <p>persona_mode 只存 scholar / gentle / strict 三种，沿用《4组 数据库设计文档》
 * 表 5-1 对 digital_person_mode 的定义。</p>
 */
@Data
public class PersonaSetting implements TimedEntity {

    private Long id;
    private Long userId;
    /** scholar / gentle / strict */
    private String personaMode;
    /** 形象标识，前端据此选择资源，不存图片地址 */
    private String avatarKey;
    /** 1 开启语音朗读，0 关闭 */
    private Integer voiceEnabled;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}