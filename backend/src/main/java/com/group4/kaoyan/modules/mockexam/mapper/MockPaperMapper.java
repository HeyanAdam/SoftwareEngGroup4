package com.group4.kaoyan.modules.mockexam.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.mockexam.entity.MockPaper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface MockPaperMapper extends BaseMapper<MockPaper> {

    /** 按主键 + 所有者查询，越权与不存在都返回 null，由 Service 区分。 */
    @Select("SELECT * FROM mock_paper WHERE id = #{id} AND user_id = #{userId}")
    MockPaper selectByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM mock_paper WHERE user_id = #{userId}")
    long countByUser(@Param("userId") Long userId);

    /** 列表分页，按创建时间倒序。 */
    @Select("SELECT * FROM mock_paper WHERE user_id = #{userId} "
            + "ORDER BY create_time DESC, id DESC LIMIT #{offset}, #{limit}")
    List<MockPaper> selectPageByUser(@Param("userId") Long userId,
                                     @Param("offset") int offset,
                                     @Param("limit") int limit);

    /**
     * 交卷回写：状态、分数、对题数与交卷时间一次更新。
     *
     * <p>WHERE 带 status = 'ANSWERING'，并发重复交卷时只有一条能命中，
     * 调用方按影响行数判定是否已被抢先提交。</p>
     */
    @Update("UPDATE mock_paper SET status = 'SCORED', score = #{score}, correct_count = #{correctCount}, "
            + "submitted_at = #{submittedAt} "
            + "WHERE id = #{id} AND user_id = #{userId} AND status = 'ANSWERING'")
    int markScored(@Param("id") Long id,
                   @Param("userId") Long userId,
                   @Param("score") BigDecimal score,
                   @Param("correctCount") int correctCount,
                   @Param("submittedAt") LocalDateTime submittedAt);
}