package com.group4.kaoyan.modules.interview.mapper;

import com.group4.kaoyan.modules.interview.entity.InterviewReport;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 复试分析报告读写。
 */
@Mapper
public interface InterviewReportMapper {

    /**
     * INSERT IGNORE：撞 uk_report_session 唯一键时静默忽略（影响行数 0），
     * 重复消费/任务重跑都不会产生第二份报告。
     */
    int insertIgnore(InterviewReport report);

    InterviewReport selectBySessionId(@Param("sessionId") Long sessionId);
}
