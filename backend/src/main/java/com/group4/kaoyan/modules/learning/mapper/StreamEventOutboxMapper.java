package com.group4.kaoyan.modules.learning.mapper;

import com.group4.kaoyan.modules.learning.entity.StreamEventOutbox;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface StreamEventOutboxMapper {

    @Insert("INSERT INTO stream_event_outbox "
            + "(event_id, topic, partition_key, message_type, payload_json, status, retry_count, "
            + " next_retry_at, last_error, published_at, create_time, update_time) "
            + "VALUES (#{eventId}, #{topic}, #{partitionKey}, #{messageType}, #{payloadJson}, "
            + " #{status}, #{retryCount}, #{nextRetryAt}, #{lastError}, #{publishedAt}, "
            + " #{createTime}, #{updateTime})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(StreamEventOutbox outbox);

    @Select("SELECT * FROM stream_event_outbox "
            + "WHERE status IN ('PENDING', 'RETRY_WAIT') "
            + "AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "ORDER BY id ASC LIMIT #{limit}")
    List<StreamEventOutbox> selectDue(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /** 多实例抢单：只有把待发记录条件更新为 PUBLISHING 的实例才能发送。 */
    @Update("UPDATE stream_event_outbox SET status = 'PUBLISHING', update_time = #{now} "
            + "WHERE id = #{id} AND status IN ('PENDING', 'RETRY_WAIT') "
            + "AND (next_retry_at IS NULL OR next_retry_at <= #{now})")
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now);

    @Update("UPDATE stream_event_outbox SET status = 'PUBLISHED', published_at = #{at}, "
            + "last_error = NULL, update_time = #{at} "
            + "WHERE id = #{id} AND status = 'PUBLISHING'")
    int markPublished(@Param("id") Long id, @Param("at") LocalDateTime at);

    @Update("UPDATE stream_event_outbox SET status = #{status}, retry_count = #{retryCount}, "
            + "next_retry_at = #{nextRetryAt}, last_error = #{lastError}, update_time = #{now} "
            + "WHERE id = #{id} AND status = 'PUBLISHING'")
    int markFailedAttempt(@Param("id") Long id,
                          @Param("status") String status,
                          @Param("retryCount") int retryCount,
                          @Param("nextRetryAt") LocalDateTime nextRetryAt,
                          @Param("lastError") String lastError,
                          @Param("now") LocalDateTime now);

    /** 实例在发送中崩溃时，5 分钟后由任一实例复位并重投。 */
    @Update("UPDATE stream_event_outbox SET status = 'RETRY_WAIT', next_retry_at = #{now}, "
            + "last_error = 'PUBLISHING 超时，已复位', update_time = #{now} "
            + "WHERE status = 'PUBLISHING' AND update_time < #{staleBefore}")
    int resetStuck(@Param("staleBefore") LocalDateTime staleBefore, @Param("now") LocalDateTime now);
}
