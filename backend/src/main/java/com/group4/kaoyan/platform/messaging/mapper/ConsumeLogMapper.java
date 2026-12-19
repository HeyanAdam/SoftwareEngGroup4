package com.group4.kaoyan.platform.messaging.mapper;

import com.group4.kaoyan.platform.messaging.entity.ConsumeLog;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

public interface ConsumeLogMapper {

    int insert(ConsumeLog log);

    ConsumeLog selectByMessage(@Param("messageId") String messageId,
                              @Param("consumerName") String consumerName);

    int markSucceeded(@Param("id") Long id);

    /** 失败一次：retry_count + 1，状态置 FAILED（允许下一轮重跑）。 */
    int failAndIncrement(@Param("id") Long id, @Param("error") String error);

    /** 原子抢占待重跑记录：失败/死信直接复位，超时 PROCESSING 才能被新实例接管。 */
    int resetProcessing(@Param("id") Long id, @Param("staleBefore") LocalDateTime staleBefore);

    int markDeadLetter(@Param("id") Long id, @Param("error") String error);
}
