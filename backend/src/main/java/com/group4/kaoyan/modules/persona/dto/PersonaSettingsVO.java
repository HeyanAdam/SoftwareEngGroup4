package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.OffsetDateTime;

/**
 * 数字人配置返回。用户从未配置过时返回默认值，不落库。
 */
public record PersonaSettingsVO(
        @JsonProperty("persona_mode") String personaMode,
        @JsonProperty("avatar_key") String avatarKey,
        @JsonProperty("voice_enabled") boolean voiceEnabled,
        @JsonProperty("create_time") OffsetDateTime createTime,
        @JsonProperty("update_time") OffsetDateTime updateTime) {
}