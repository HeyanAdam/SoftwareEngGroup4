// [精读] 所属任务：全文检索（搜索历史 Mapper）。
// [精读] 关键查询：selectRecent 按用户查最近搜索（可按关键词模糊过滤）；selectHot 按时间窗口聚合关键词次数并排序（热门搜索数据源）；写入走 BaseMapper.insert。
package com.group4.kaoyan.modules.search.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.search.entity.SearchHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface SearchHistoryMapper extends BaseMapper<SearchHistory> {

    @Select("""
            SELECT id, user_id, keyword, subject_code, result_count, created_at
            FROM search_history
            WHERE user_id = #{userId}
              AND (#{keyword} = '' OR keyword LIKE CONCAT('%', #{keyword}, '%'))
            ORDER BY created_at DESC
            LIMIT #{limit}
            """)
    List<SearchHistory> selectRecent(@Param("userId") Long userId,
                                      @Param("keyword") String keyword,
                                      @Param("limit") int limit);

    @Select("""
            SELECT NULL AS id, NULL AS user_id, keyword, subject_code,
                   COUNT(*) AS result_count, MAX(created_at) AS created_at
            FROM search_history
            WHERE created_at >= #{since}
              AND (#{subjectCode} = 'ALL' OR subject_code = #{subjectCode}
                   OR subject_code IS NULL)
            GROUP BY keyword, subject_code
            ORDER BY COUNT(*) DESC, MAX(created_at) DESC
            LIMIT #{limit}
            """)
    List<SearchHistory> selectHot(@Param("since") LocalDateTime since,
                                   @Param("subjectCode") String subjectCode,
                                   @Param("limit") int limit);
}
