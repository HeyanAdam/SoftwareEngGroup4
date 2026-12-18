package com.group4.kaoyan.modules.mockexam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaperQuestion;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface MockPaperQuestionMapper extends BaseMapper<MockPaperQuestion> {

    /** 批量写入明细，一条 SQL 完成；调用前必须保证 list 非空。 */
    @Insert("<script>"
            + "INSERT INTO mock_paper_question (paper_id, question_id, seq, score, user_answer, correct) VALUES "
            + "<foreach collection='list' item='it' separator=','>"
            + "(#{it.paperId}, #{it.questionId}, #{it.seq}, #{it.score}, #{it.userAnswer}, #{it.correct})"
            + "</foreach>"
            + "</script>")
    int insertBatch(@Param("list") List<MockPaperQuestion> list);

    /** 卷内全部明细，按顺序返回。 */
    @Select("SELECT * FROM mock_paper_question WHERE paper_id = #{paperId} ORDER BY seq ASC")
    List<MockPaperQuestion> selectByPaperId(@Param("paperId") Long paperId);

    /** 判分后回写单题答案与对错。 */
    @Update("UPDATE mock_paper_question SET user_answer = #{userAnswer}, correct = #{correct} "
            + "WHERE paper_id = #{paperId} AND question_id = #{questionId}")
    int updateAnswer(@Param("paperId") Long paperId,
                     @Param("questionId") Long questionId,
                     @Param("userAnswer") String userAnswer,
                     @Param("correct") int correct);
}