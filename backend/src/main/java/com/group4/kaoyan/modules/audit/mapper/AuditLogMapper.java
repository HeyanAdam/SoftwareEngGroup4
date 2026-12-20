package com.group4.kaoyan.modules.audit.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.group4.kaoyan.modules.audit.entity.AuditLogRecord;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AuditLogMapper {

    int insert(AuditLogRecord record);

    List<AuditLogRecord> selectByModule(@Param("module") String module,
                                        @Param("action") String action,
                                        @Param("resourceType") String resourceType,
                                        @Param("resourceId") String resourceId,
                                        @Param("requestId") String requestId,
                                        @Param("from") LocalDateTime from,
                                        @Param("to") LocalDateTime to,
                                        @Param("offset") int offset,
                                        @Param("size") int size);

    long countByModule(@Param("module") String module,
                       @Param("action") String action,
                       @Param("resourceType") String resourceType,
                       @Param("resourceId") String resourceId,
                       @Param("requestId") String requestId,
                       @Param("from") LocalDateTime from,
                       @Param("to") LocalDateTime to);

    /** 按主键取单条：恢复操作要读它自己的 before_json 与资源定位信息。 */
    AuditLogRecord selectById(@Param("id") Long id);
}
