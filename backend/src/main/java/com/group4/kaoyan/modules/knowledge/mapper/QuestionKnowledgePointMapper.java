package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.QuestionKnowledgePoint;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface QuestionKnowledgePointMapper extends BaseMapper<QuestionKnowledgePoint> {

    @Delete("DELETE FROM question_knowledge_point WHERE question_id = #{questionId}")
    int deleteByQuestionId(@Param("questionId") Long questionId);

    /** 题目的主知识点，权重高的在前。 */
    @Select("SELECT knowledge_point_id FROM question_knowledge_point "
            + "WHERE question_id = #{questionId} AND relation_type = 'PRIMARY' "
            + "ORDER BY weight DESC, id ASC")
    List<Long> selectPrimaryKpIds(@Param("questionId") Long questionId);

    /** 某知识点下的全部主关联题目。 */
    @Select("SELECT question_id FROM question_knowledge_point "
            + "WHERE knowledge_point_id = #{knowledgePointId} AND relation_type = 'PRIMARY' "
            + "ORDER BY question_id ASC")
    List<Long> selectQuestionIdsByKp(@Param("knowledgePointId") Long knowledgePointId);
}
