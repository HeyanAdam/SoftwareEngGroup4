package com.group4.kaoyan.modules.knowledge.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.knowledge.entity.Question;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface QuestionMapper extends BaseMapper<Question> {

    /** 某科目下已审核通过且已发布的题目，供推荐候选使用。 */
    @Select("SELECT * FROM question "
            + "WHERE subject = #{subject} AND review_status = 'APPROVED' AND publish_status = 'PUBLISHED'")
    List<Question> selectPublishedBySubject(@Param("subject") String subject);

    /** 学生练习页可用的学科，只从已审核且已发布的题目中统计。 */
    @Select("SELECT DISTINCT subject FROM question "
            + "WHERE review_status = 'APPROVED' AND publish_status = 'PUBLISHED' ORDER BY subject")
    List<String> selectPublishedSubjects();
}
