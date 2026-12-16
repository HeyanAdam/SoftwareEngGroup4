package com.group4.kaoyan.modules.noticecalendar.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 政策 / 院校通知（V33 kaoyan_notice）。只返回 PUBLISHED，草稿对学生 404。 */
@Data
@TableName("kaoyan_notice")
public class KaoyanNotice {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String title;

    /** POLICY 政策 / SCHOOL 院校 / EXAM 考试 */
    private String category;

    private Long schoolId;

    private String summary;

    private String content;

    /** 原文链接：真实通知必须能点回官方页面 */
    private String sourceUrl;

    /** DRAFT / PUBLISHED */
    private String publishStatus;

    private LocalDateTime publishAt;

    private Long authorId;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
