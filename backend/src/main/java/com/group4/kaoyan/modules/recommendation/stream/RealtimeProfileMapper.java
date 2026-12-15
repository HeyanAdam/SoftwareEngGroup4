package com.group4.kaoyan.modules.recommendation.stream;

import com.group4.kaoyan.modules.learning.dto.RealtimeProfileView;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface RealtimeProfileMapper {

    @Select("SELECT user_id, subject_code, knowledge_point_id, mastery_score, confusion_score, "
            + "question_count_5m, wrong_count_30m, correct_rate_7d, recommendation_click_rate, "
            + "last_active_at, profile_version, NULL AS last_message_id "
            + "FROM realtime_user_profile "
            + "WHERE user_id = #{userId} AND subject_code = #{subjectCode} "
            + "AND knowledge_point_id = #{knowledgePointId} LIMIT 1")
    RealtimeProfileView select(@Param("userId") Long userId,
                               @Param("subjectCode") String subjectCode,
                               @Param("knowledgePointId") Long knowledgePointId);

    @Select("SELECT user_id, subject_code, knowledge_point_id, mastery_score, confusion_score, "
            + "question_count_5m, wrong_count_30m, correct_rate_7d, recommendation_click_rate, "
            + "last_active_at, profile_version, NULL AS last_message_id "
            + "FROM realtime_user_profile "
            + "WHERE user_id = #{userId} "
            + "ORDER BY last_active_at DESC, update_time DESC LIMIT 1")
    RealtimeProfileView selectLatestByUser(@Param("userId") Long userId);
}
