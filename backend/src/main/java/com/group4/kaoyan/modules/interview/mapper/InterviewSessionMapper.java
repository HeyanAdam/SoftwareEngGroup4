package com.group4.kaoyan.modules.interview.mapper;

import com.group4.kaoyan.modules.interview.dto.SessionListRow;
import com.group4.kaoyan.modules.interview.entity.InterviewSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 复试会话读写。
 *
 * <p>状态机全部走条件 UPDATE（WHERE status = 旧状态），影响行数为 0
 * 即代表并发冲突或非法跳转，由 Service 决定 409 还是幂等返回。</p>
 */
@Mapper
public interface InterviewSessionMapper {

    int insert(InterviewSession session);

    InterviewSession selectById(@Param("id") Long id);

    /** CREATED → UPLOADED：绑定媒体，条件更新，重复绑定第二次返回 0。 */
    int bindMedia(@Param("id") Long id,
                  @Param("userId") Long userId,
                  @Param("mediaFileId") Long mediaFileId,
                  @Param("durationSeconds") Integer durationSeconds,
                  @Param("submittedAt") LocalDateTime submittedAt);

    /** UPLOADED/FAILED → ANALYZING：FAILED 也放行，支持分析失败后重试。 */
    int startAnalyze(@Param("id") Long id);

    /** ANALYZING → FINISHED。 */
    int markFinished(@Param("id") Long id);

    /** ANALYZING/UPLOADED → FAILED，fail_reason 由调用方截断到 500 字。 */
    int markFailed(@Param("id") Long id, @Param("failReason") String failReason);

    /** 分页只查本人，连表带题目摘要；offset 从 0 起。 */
    List<SessionListRow> selectPageByUser(@Param("userId") Long userId,
                                          @Param("offset") int offset,
                                          @Param("size") int size);

    long countByUser(@Param("userId") Long userId);
}
