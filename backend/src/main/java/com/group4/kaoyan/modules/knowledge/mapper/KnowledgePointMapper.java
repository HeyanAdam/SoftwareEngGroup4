package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KnowledgePointMapper extends BaseMapper<KnowledgePoint> {

    /** 取某科目下全部知识点，按父节点+排序号排列，供树形结构组装 */
    @Select("SELECT * FROM knowledge_point WHERE subject = #{subject} AND status = 1 "
            + "ORDER BY parent_id, sort, id")
    List<KnowledgePoint> selectTreeBySubject(String subject);
}
