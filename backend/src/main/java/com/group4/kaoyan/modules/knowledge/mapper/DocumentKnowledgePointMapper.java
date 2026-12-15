package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.KbDocumentKnowledgePoint;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DocumentKnowledgePointMapper extends BaseMapper<KbDocumentKnowledgePoint> {

    @Delete("DELETE FROM kb_document_knowledge_point WHERE document_id = #{documentId}")
    int deleteByDocumentId(@Param("documentId") Long documentId);

}
