package com.group4.kaoyan.modules.learning.mapper;

import com.group4.kaoyan.modules.learning.entity.UserKnowledgeState;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

@Mapper
public interface UserKnowledgeStateMapper {

    @Select("SELECT * FROM user_knowledge_state "
            + "WHERE user_id = #{userId} AND knowledge_point_id = #{kpId} LIMIT 1")
    UserKnowledgeState selectByUserAndKp(@Param("userId") Long userId,
                                         @Param("kpId") Long kpId);

    @Insert("INSERT INTO user_knowledge_state "
            + "(user_id, knowledge_point_id, mastery_score, short_term_confusion, evidence_count, "
            + " question_count_7d, wrong_count_7d, repeated_count_7d, last_event_at, last_recommended_at, "
            + " version, create_time, update_time) "
            + "VALUES (#{userId}, #{knowledgePointId}, #{masteryScore}, #{shortTermConfusion}, #{evidenceCount}, "
            + " #{questionCount7d}, #{wrongCount7d}, #{repeatedCount7d}, #{lastEventAt}, #{lastRecommendedAt}, "
            + " #{version}, #{createTime}, #{updateTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserKnowledgeState state);

    @Update("UPDATE user_knowledge_state SET "
            + " mastery_score = #{masteryScore}, short_term_confusion = #{shortTermConfusion}, "
            + " evidence_count = #{evidenceCount}, question_count_7d = #{questionCount7d}, "
            + " wrong_count_7d = #{wrongCount7d}, repeated_count_7d = #{repeatedCount7d}, "
            + " last_event_at = #{lastEventAt}, version = version + 1, update_time = #{updateTime} "
            + "WHERE id = #{id} AND user_id = #{userId}")
    int update(UserKnowledgeState state);

    @Update("UPDATE user_knowledge_state SET last_recommended_at = #{at}, update_time = #{at} "
            + "WHERE user_id = #{userId} AND knowledge_point_id = #{kpId}")
    int touchRecommended(@Param("userId") Long userId,
                         @Param("kpId") Long kpId,
                         @Param("at") LocalDateTime at);
}
