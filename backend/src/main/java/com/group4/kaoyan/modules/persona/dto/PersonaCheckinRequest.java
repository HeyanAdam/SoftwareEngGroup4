package com.group4.kaoyan.modules.persona.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 打卡请求。日期不由客户端指定，服务端统一取 Asia/Shanghai 当天，
 * 避免改本地时间刷连续天数。
 */
public record PersonaCheckinRequest(
        @JsonProperty("study_duration")
        @JsonAlias("studyDuration")
        Integer studyDuration) {
}