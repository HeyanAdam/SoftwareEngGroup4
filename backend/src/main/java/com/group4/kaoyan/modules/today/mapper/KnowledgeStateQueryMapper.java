package com.group4.kaoyan.modules.today.mapper;

import com.group4.kaoyan.modules.today.entity.KnowledgeStateRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 知识点掌握度只读查询（手册 §5）。
 *
 * <p>{@code subject} 只作为绑定参数使用，不拼接动态 SQL；
 * 时间衰减与分数更新仍由 {@code KnowledgeStateService} 负责，这里只读取当前快照。</p>
 */
@Mapper
public interface KnowledgeStateQueryMapper {

    /** 薄弱判定：{@code evidence_count >= 2 AND mastery_score <= 0.60}（需要继续练习/巩固的集合）。 */
    String WEAK_CONDITION = "s.mastery_score &lt;= 0.60 AND s.evidence_count &gt;= 2 ";

    @Select({"<script>",
            "SELECT s.knowledge_point_id AS knowledgePointId, k.name AS name, k.subject AS subject,",
            " s.mastery_score AS masteryScore, s.evidence_count AS evidenceCount,",
            " s.wrong_count_7d AS wrongCount7d, s.question_count_7d AS questionCount7d,",
            " s.last_event_at AS lastEventAt",
            " FROM user_knowledge_state s",
            " JOIN knowledge_point k ON k.id = s.knowledge_point_id",
            " WHERE s.user_id = #{userId}",
            " <if test=\"subject != null\"> AND k.subject = #{subject}</if>",
            " <if test=\"weakOnly\"> AND " + WEAK_CONDITION + "</if>",
            " ORDER BY s.mastery_score ASC, s.last_event_at DESC, s.knowledge_point_id ASC",
            " LIMIT #{offset}, #{limit}",
            "</script>"})
    List<KnowledgeStateRow> selectPage(@Param("userId") Long userId,
                                       @Param("subject") String subject,
                                       @Param("weakOnly") boolean weakOnly,
                                       @Param("offset") int offset,
                                       @Param("limit") int limit);

    @Select({"<script>",
            "SELECT COUNT(*) FROM user_knowledge_state s",
            " JOIN knowledge_point k ON k.id = s.knowledge_point_id",
            " WHERE s.user_id = #{userId}",
            " <if test=\"subject != null\"> AND k.subject = #{subject}</if>",
            " <if test=\"weakOnly\"> AND " + WEAK_CONDITION + "</if>",
            "</script>"})
    long count(@Param("userId") Long userId,
               @Param("subject") String subject,
               @Param("weakOnly") boolean weakOnly);
}