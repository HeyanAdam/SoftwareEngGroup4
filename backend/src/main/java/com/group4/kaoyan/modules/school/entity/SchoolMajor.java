package com.group4.kaoyan.modules.school.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 院校专业（V32 school_major）。deepLink SCHOOL 的 {id} 就是本表主键。 */
@Data
@TableName("school_major")
public class SchoolMajor {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long schoolId;

    /** 专业代码，如 081200 */
    private String majorCode;

    private String majorName;

    /** ACADEMIC 学硕 / PROFESSIONAL 专硕 */
    private String degreeType;

    private String collegeName;

    /** 101|201|301|408 */
    private String examSubjects;

    private Integer deleted;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
