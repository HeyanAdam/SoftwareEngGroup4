package com.group4.kaoyan.modules.learning.mapper;

import com.group4.kaoyan.modules.learning.entity.LearningEvent;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface LearningEventMapper {

    @Select("SELECT * FROM learning_event WHERE idempotency_key = #{key} LIMIT 1")
    LearningEvent selectByIdempotencyKey(@Param("key") String key);

    @Insert("INSERT INTO learning_event "
            + "(user_id, event_type, source_type, source_id, message_id, knowledge_point_id, intent, "
            + " confidence, value, idempotency_key, occurred_at, create_time) "
            + "VALUES (#{userId}, #{eventType}, #{sourceType}, #{sourceId}, #{messageId}, #{knowledgePointId}, "
            + " #{intent}, #{confidence}, #{value}, #{idempotencyKey}, #{occurredAt}, #{createTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(LearningEvent event);

    @Select("SELECT COUNT(*) FROM learning_event "
            + "WHERE user_id = #{userId} AND knowledge_point_id = #{kpId} "
            + "AND event_type = #{eventType} AND occurred_at >= #{since}")
    int countByUserKpTypeSince(@Param("userId") Long userId,
                               @Param("kpId") Long kpId,
                               @Param("eventType") String eventType,
                               @Param("since") LocalDateTime since);
}
