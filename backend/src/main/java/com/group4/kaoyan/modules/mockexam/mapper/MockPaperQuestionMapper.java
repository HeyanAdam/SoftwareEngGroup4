package com.group4.kaoyan.modules.mockexam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MockPaperQuestionMapper extends BaseMapper<MockPaperQuestion> {

    @Select("SELECT * FROM mock_paper_question WHERE paper_id = #{paperId} ORDER BY seq ASC")
    List<MockPaperQuestion> selectByPaperId(@Param("paperId") Long paperId);
}
