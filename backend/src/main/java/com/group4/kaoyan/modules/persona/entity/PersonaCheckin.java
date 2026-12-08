package com.group4.kaoyan.modules.persona.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 数字人每日打卡 (persona_checkin)。一个用户一天最多一行，由唯一键
 * uk_persona_checkin_user_date 兜底，重复打卡在数据库层就被拒绝。
 *
 * <p>连续打卡天数不落库：它是序列性质，无法像计数那样增量维护，
 * 由服务端按日期序列实时计算（与 StudyTask 不存 OVERDUE 的处理一致）。</p>
 */
@Data
public class PersonaCheckin {

    private Long id;
    private Long userId;
    /** 打卡日期，取服务端 Asia/Shanghai 的当天，不信任客户端传入 */
    private LocalDate checkinDate;
    /** 当日学习时长（分钟） */
    private Integer studyDuration;
    private LocalDateTime checkinTime;
}