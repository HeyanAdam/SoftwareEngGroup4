package com.group4.kaoyan.modules.interview.mapper;

import com.group4.kaoyan.modules.interview.entity.InterviewQuestion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 复试题库读取。题库由迁移 seed 维护，后端只读。
 */
@Mapper
public interface InterviewQuestionMapper {

    /** 只查 publish_status='PUBLISHED'，subject/category 为空时不过滤。 */
    List<InterviewQuestion> selectPublished(@Param("subject") String subject,
                                            @Param("category") String category);

    /** 按 id 取已发布题目；不存在或未发布返回 null（调用方按 404 处理）。 */
    InterviewQuestion selectPublishedById(@Param("id") Long id);

    /** 按 id 取题目（不限发布状态）：会话详情回显历史题目用。 */
    InterviewQuestion selectById(@Param("id") Long id);
}
