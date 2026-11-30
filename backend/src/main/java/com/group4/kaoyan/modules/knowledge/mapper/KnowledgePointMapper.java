package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.KnowledgePoint;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface KnowledgePointMapper extends BaseMapper<KnowledgePoint> {

    /** 取某科目下全部知识点，按父节点+排序号排列，供树形结构组装 */
    @Select("SELECT * FROM knowledge_point WHERE subject = #{subject} AND status = 1 "
            + "ORDER BY parent_id, sort, id")
    List<KnowledgePoint> selectTreeBySubject(String subject);

    /**
     * 全部启用知识点，只取科目识别需要的三列。
     *
     * <p>科目识别按“问题里出现的知识点名称/别名”反推科目，因此需要一次拿全量字典；
     * 数据量是几十条级别，由 {@code SubjectRecognitionService} 做本地缓存，不逐次查库。</p>
     */
    @Select("SELECT id, subject, name FROM knowledge_point WHERE status = 1")
    List<KnowledgePoint> selectEnabled();

    /** AI 动态出题时复用同名知识点，避免每次刷新都新建一个。 */
    @Select("SELECT * FROM knowledge_point WHERE status = 1 "
            + "AND subject = #{subject} AND name = #{name} ORDER BY id ASC LIMIT 1")
    KnowledgePoint selectByNameAndSubject(@Param("subject") String subject, @Param("name") String name);
}
