package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 知识点（契约第 6.2 节）。
 *
 * <p>{@code code} 是稳定 ID，格式 {@code KP_MATH1_<MODULE>_<3位>}，创建后不可修改；
 * 名称可以改、code 不能改，文档、题库、埋点、推荐全部引用它。</p>
 */
@Data
@TableName("knowledge_point")
public class KnowledgePoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 稳定 ID：KP_MATH1_CALC_007 */
    private String code;

    /** 科目：数学一 */
    private String subject;

    /** 父知识点，根节点为 null */
    private Long parentId;

    private String name;

    private String description;

    /** 考纲要求 */
    private String examRequirement;

    /** EASY / MEDIUM / HARD */
    private String difficulty;

    private Integer sort;

    /** 1 启用 0 停用 */
    private Integer status;

    private Integer version;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
