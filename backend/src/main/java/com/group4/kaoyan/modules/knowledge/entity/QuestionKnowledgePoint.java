package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 题目-知识点关系（契约第 8.2 节）。
 */
@Data
@TableName("question_knowledge_point")
public class QuestionKnowledgePoint {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long questionId;

    private Long knowledgePointId;

    private String relationType;

    private BigDecimal weight;
}
