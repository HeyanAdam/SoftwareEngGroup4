package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 修改数字人配置。三个字段都是可选的，传 null 表示该项保持原值，
 * 便于前端只切换语音开关时不必回传整份配置。
 */
public record PersonaSettingsUpdateRequest(
        @JsonProperty("persona_mode")
        @JsonAlias("personaMode")
        String personaMode,

        @JsonProperty("avatar_key")
        @JsonAlias("avatarKey")
        String avatarKey,

        @JsonProperty("voice_enabled")
        @JsonAlias("voiceEnabled")
        Boolean voiceEnabled) {
}