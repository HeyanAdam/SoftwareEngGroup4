package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 文档-知识点关系（契约第 7.4 节）。
 */
@Data
@TableName("kb_document_knowledge_point")
public class KbDocumentKnowledgePoint {

    public static final String RELATION_PRIMARY = "PRIMARY";
    public static final String RELATION_PREREQUISITE = "PREREQUISITE";
    public static final String RELATION_RELATED = "RELATED";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long documentId;

    private Long knowledgePointId;

    /** PRIMARY / PREREQUISITE / RELATED */
    private String relationType;

    private BigDecimal weight;
}
