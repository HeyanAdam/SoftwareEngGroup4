package com.group4.kaoyan.modules.school.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 院校（V32 school）。名称只用于展示，关联一律走 school.id。 */
@Data
@TableName("school")
public class School {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    private String province;

    private String city;

    /** 985 / 211 / 双一流 / 普通 */
    private String level;

    /** 综合 / 理工 / 师范 / 财经 */
    private String schoolType;

    private String intro;

    /** DRAFT / PUBLISHED */
    private String publishStatus;

    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
