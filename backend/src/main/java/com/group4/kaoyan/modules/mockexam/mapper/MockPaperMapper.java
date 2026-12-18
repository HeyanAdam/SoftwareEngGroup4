package com.group4.kaoyan.modules.mockexam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface MockPaperMapper extends BaseMapper<MockPaper> {

    @Select("SELECT * FROM mock_paper WHERE id = #{paperId} FOR UPDATE")
    MockPaper selectByIdForUpdate(@Param("paperId") Long paperId);

    @Select("SELECT * FROM mock_paper WHERE user_id = #{userId} "
            + "ORDER BY create_time DESC, id DESC LIMIT #{offset}, #{limit}")
    List<MockPaper> selectPageByUser(@Param("userId") Long userId,
                                     @Param("offset") int offset,
                                     @Param("limit") int limit);

    @Select("SELECT COUNT(*) FROM mock_paper WHERE user_id = #{userId}")
    long countByUser(@Param("userId") Long userId);
}
