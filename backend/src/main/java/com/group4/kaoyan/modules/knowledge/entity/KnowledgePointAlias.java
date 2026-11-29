package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 知识点别名（契约第 6.3 节）：同一知识点下别名唯一。
 */
@Data
@TableName("knowledge_point_alias")
public class KnowledgePointAlias {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long knowledgePointId;

    private String alias;
}
