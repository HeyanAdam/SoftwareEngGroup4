package com.group4.kaoyan.platform.cleanup;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface ResourceCleanupMapper {

    @Insert("INSERT IGNORE INTO sys_resource_cleanup_task "
            + "(task_type, resource_key, status, attempts, create_time, update_time) "
            + "VALUES (#{taskType}, #{resourceKey}, 'PENDING', 0, NOW(), NOW())")
    int enqueue(@Param("taskType") String taskType, @Param("resourceKey") String resourceKey);

    @Select("SELECT * FROM sys_resource_cleanup_task "
            + "WHERE status IN ('PENDING', 'RETRY_WAIT') "
            + "AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "ORDER BY id LIMIT #{limit}")
    List<ResourceCleanupTask> selectDue(@Param("now") LocalDateTime now, @Param("limit") int limit);

    @Update("UPDATE sys_resource_cleanup_task "
            + "SET status = 'PROCESSING', attempts = attempts + 1, update_time = NOW() "
            + "WHERE id = #{id} AND status IN ('PENDING', 'RETRY_WAIT')")
    int claim(@Param("id") Long id);

    @Update("UPDATE sys_resource_cleanup_task "
            + "SET status = 'DONE', last_error = NULL, finished_at = NOW(), update_time = NOW() "
            + "WHERE id = #{id} AND status = 'PROCESSING'")
    int markDone(@Param("id") Long id);

    @Update("UPDATE sys_resource_cleanup_task "
            + "SET status = #{status}, next_retry_at = #{nextRetryAt}, "
            + "last_error = #{lastError}, finished_at = #{finishedAt}, update_time = NOW() "
            + "WHERE id = #{id} AND status = 'PROCESSING'")
    int markFailed(@Param("id") Long id,
                   @Param("status") String status,
                   @Param("nextRetryAt") LocalDateTime nextRetryAt,
                   @Param("lastError") String lastError,
                   @Param("finishedAt") LocalDateTime finishedAt);

    @Update("UPDATE sys_resource_cleanup_task "
            + "SET status = 'RETRY_WAIT', next_retry_at = NOW(), "
            + "last_error = 'PROCESSING 超时，已复位', update_time = NOW() "
            + "WHERE status = 'PROCESSING' AND update_time < #{staleBefore}")
    int resetStuck(@Param("staleBefore") LocalDateTime staleBefore);
}
