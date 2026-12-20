package com.group4.kaoyan.modules.question.mapper;

import com.group4.kaoyan.modules.question.entity.QuestionAttempt;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface QuestionAttemptMapper {

    @Select("SELECT * FROM question_attempt WHERE id = #{id}")
    QuestionAttempt selectById(@Param("id") Long id);

    @Select("SELECT * FROM question_attempt "
            + "WHERE user_id = #{userId} AND recommendation_id = #{recommendationId} "
            + "ORDER BY id ASC LIMIT 1")
    QuestionAttempt selectByUserAndRecommendation(@Param("userId") Long userId,
                                                  @Param("recommendationId") Long recommendationId);

    /** 普通刷题刷新页面时复用尚未提交的记录，避免不断产生重复的 STARTED 记录。 */
    @Select("SELECT * FROM question_attempt "
            + "WHERE user_id = #{userId} AND question_id = #{questionId} AND status = 'STARTED' "
            + "ORDER BY id DESC LIMIT 1")
    QuestionAttempt selectOpenByUserAndQuestion(@Param("userId") Long userId,
                                                @Param("questionId") Long questionId);

    /** 用户在某学科已提交过的题目；用于按题序寻找下一道未答题。 */
    @Select("SELECT DISTINCT qa.question_id FROM question_attempt qa "
            + "JOIN question q ON q.id = qa.question_id "
            + "WHERE qa.user_id = #{userId} AND q.subject = #{subject} "
            + "AND qa.status = 'SUBMITTED' "
            + "AND q.review_status = 'APPROVED' AND q.publish_status = 'PUBLISHED'")
    List<Long> selectSubmittedQuestionIds(@Param("userId") Long userId,
                                          @Param("subject") String subject);

    @Select("SELECT * FROM question_attempt "
            + "WHERE user_id = #{userId} AND started_at >= #{since} ORDER BY started_at DESC")
    List<QuestionAttempt> selectRecentByUser(@Param("userId") Long userId,
                                             @Param("since") LocalDateTime since);

    @Insert("INSERT INTO question_attempt "
            + "(user_id, question_id, recommendation_id, task_id, answer, correct, status, "
            + " started_at, submitted_at, duration_seconds, source, source_ref_id, mastered, last_wrong_at) "
            + "VALUES (#{userId}, #{questionId}, #{recommendationId}, #{taskId}, #{answer}, #{correct}, "
            + " #{status}, #{startedAt}, #{submittedAt}, #{durationSeconds}, "
            + " COALESCE(#{source}, 'PRACTICE'), #{sourceRefId}, COALESCE(#{mastered}, 0), #{lastWrongAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(QuestionAttempt attempt);

    @Update("UPDATE question_attempt SET answer = #{answer}, correct = #{correct}, status = #{status}, "
            + " submitted_at = #{submittedAt}, duration_seconds = #{durationSeconds}, "
            + " last_wrong_at = #{lastWrongAt} "
            + "WHERE id = #{id} AND user_id = #{userId} AND status = 'STARTED'")
    int submit(QuestionAttempt attempt);
}
