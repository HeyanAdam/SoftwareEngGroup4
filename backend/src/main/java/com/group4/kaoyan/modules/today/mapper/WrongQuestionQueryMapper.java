package com.group4.kaoyan.modules.today.mapper;

import com.group4.kaoyan.modules.today.entity.WrongQuestionRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 错题查询与「已掌握」标记（手册 §6、§7）。
 *
 * <p>不新建错题表：错题 = {@code question_attempt} 里 {@code correct = 0} 且
 * {@code mastered = 0} 的记录，按 {@code question_id} 聚合；四个公共列
 * + {@code idx_attempt_user_wrong} 由组长在 V30 交付。</p>
 */
@Mapper
public interface WrongQuestionQueryMapper {

    /**
     * 同一题只出一条：按 {@code question_id} 聚合，取最近错误时间与错误次数。
     * 时间兜底 {@code COALESCE(last_wrong_at, submitted_at, started_at)}，
     * 兼容 V30 之前没有 {@code last_wrong_at} 的历史数据（V30 已回填，这里再兜一层）。
     */
    @Select({"<script>",
            "SELECT a.question_id AS questionId, q.stem AS stem, q.subject AS subject,",
            " q.difficulty AS difficulty,",
            " (SELECT qkp.knowledge_point_id FROM question_knowledge_point qkp",
            "   WHERE qkp.question_id = q.id AND qkp.relation_type = 'PRIMARY'",
            "   ORDER BY qkp.weight DESC, qkp.id ASC LIMIT 1) AS knowledgePointId,",
            " (SELECT kp.name FROM question_knowledge_point qkp",
            "   JOIN knowledge_point kp ON kp.id = qkp.knowledge_point_id",
            "   WHERE qkp.question_id = q.id AND qkp.relation_type = 'PRIMARY'",
            "   ORDER BY qkp.weight DESC, qkp.id ASC LIMIT 1) AS knowledgePointName,",
            " COUNT(*) AS wrongCount,",
            " MAX(COALESCE(a.last_wrong_at, a.submitted_at, a.started_at)) AS lastWrongAt",
            " FROM question_attempt a",
            " JOIN question q ON q.id = a.question_id",
            " WHERE a.user_id = #{userId} AND a.correct = 0 AND a.mastered = 0",
            " <if test=\"subject != null\"> AND q.subject = #{subject}</if>",
            " <if test=\"knowledgePointId != null\">",
            "   AND EXISTS (SELECT 1 FROM question_knowledge_point x",
            "               WHERE x.question_id = a.question_id",
            "                 AND x.knowledge_point_id = #{knowledgePointId})",
            " </if>",
            " GROUP BY a.question_id, q.id, q.stem, q.subject, q.difficulty",
            " ORDER BY lastWrongAt DESC, a.question_id DESC",
            " LIMIT #{offset}, #{limit}",
            "</script>"})
    List<WrongQuestionRow> selectPage(@Param("userId") Long userId,
                                      @Param("knowledgePointId") Long knowledgePointId,
                                      @Param("subject") String subject,
                                      @Param("offset") int offset,
                                      @Param("limit") int limit);

    @Select({"<script>",
            "SELECT COUNT(DISTINCT a.question_id)",
            " FROM question_attempt a",
            " JOIN question q ON q.id = a.question_id",
            " WHERE a.user_id = #{userId} AND a.correct = 0 AND a.mastered = 0",
            " <if test=\"subject != null\"> AND q.subject = #{subject}</if>",
            " <if test=\"knowledgePointId != null\">",
            "   AND EXISTS (SELECT 1 FROM question_knowledge_point x",
            "               WHERE x.question_id = a.question_id",
            "                 AND x.knowledge_point_id = #{knowledgePointId})",
            " </if>",
            "</script>"})
    long count(@Param("userId") Long userId,
               @Param("knowledgePointId") Long knowledgePointId,
               @Param("subject") String subject);

    /**
     * 标记已掌握。按题更新该用户全部未掌握的错误记录：
     * 错题本按题聚合，只更新「最新一条」会让同一题的历史错误行继续留在列表里。
     * 不删除任何 {@code question_attempt}，历史保留。
     */
    @Update("UPDATE question_attempt SET mastered = 1 "
            + "WHERE user_id = #{userId} AND question_id = #{questionId} "
            + "AND correct = 0 AND mastered = 0")
    int markMastered(@Param("userId") Long userId,
                     @Param("questionId") Long questionId);

    /** 该用户对某题是否有任何答题记录（用于区分 404 / 403 / 幂等）。 */
    @Select("SELECT COUNT(*) FROM question_attempt "
            + "WHERE user_id = #{userId} AND question_id = #{questionId}")
    long countByUserAndQuestion(@Param("userId") Long userId,
                                @Param("questionId") Long questionId);

    /** 该用户对某题是否有错误记录（答过但全对 → 没有可标记的错题 → 404）。 */
    @Select("SELECT COUNT(*) FROM question_attempt "
            + "WHERE user_id = #{userId} AND question_id = #{questionId} AND correct = 0")
    long countWrongByUserAndQuestion(@Param("userId") Long userId,
                                     @Param("questionId") Long questionId);

    /** 未掌握错题的主知识点；没有未掌握记录时返回 null。 */
    @Select("SELECT qkp.knowledge_point_id FROM question_attempt a "
            + "JOIN question_knowledge_point qkp ON qkp.question_id = a.question_id "
            + "AND qkp.relation_type = 'PRIMARY' "
            + "WHERE a.user_id = #{userId} AND a.question_id = #{questionId} "
            + "AND a.correct = 0 AND a.mastered = 0 "
            + "ORDER BY qkp.weight DESC, qkp.id ASC LIMIT 1")
    Long selectUnmasteredKnowledgePointId(@Param("userId") Long userId,
                                          @Param("questionId") Long questionId);

    /** 全站对该题是否有答题记录（判断「题存在但属于别人」→ 403）。 */
    @Select("SELECT COUNT(*) FROM question_attempt WHERE question_id = #{questionId}")
    long countByQuestion(@Param("questionId") Long questionId);

    /** 标记后仍未掌握的错题题数，用于返回后续列表状态。 */
    @Select("SELECT COUNT(DISTINCT question_id) FROM question_attempt "
            + "WHERE user_id = #{userId} AND correct = 0 AND mastered = 0")
    long countUnmastered(@Param("userId") Long userId);
}
