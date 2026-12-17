package com.group4.kaoyan.modules.noticecalendar.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 考研日历节点（V33 kaoyan_calendar）。 */
@Data
@TableName("kaoyan_calendar")
public class KaoyanCalendar {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 考试年份，如 2027 表示 2027 年入学 */
    private Integer year;

    /** 大纲/预报名/正式报名/确认/准考证/初试/成绩/国家线/复试/调剂 */
    private String stage;

    private String title;

    private LocalDate startDate;

    private LocalDate endDate;

    private String content;

    private Long noticeId;

    /** DRAFT / PUBLISHED */
    private String publishStatus;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
