package com.group4.kaoyan.modules.persona.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 每日学习打卡，对应 {@code study_checkin}，一个用户一天一条。
 *
 * <p>{@code currentStreakDays} 存的是当次打卡时算出的连续天数，
 * 日历要还原"那天是连续第几天"，所以随行落库，不做实时计算。</p>
 */
@Data
public class StudyCheckin implements TimedEntity {

    private Long id;

    private Long userId;

    private LocalDate checkinDate;

    private Integer studyMinutes;

    /** GREAT / GOOD / NORMAL / LOW */
    private String mood;

    private String note;

    private Integer currentStreakDays;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}