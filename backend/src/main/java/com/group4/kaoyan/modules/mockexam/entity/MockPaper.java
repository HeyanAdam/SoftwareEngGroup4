package com.group4.kaoyan.modules.mockexam.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模考试卷（V48 mock_paper）。
 *
 * <p>状态机 CREATED → ANSWERING → SUBMITTED → SCORED，其中 SUBMITTED 只作事务内中间态，
 * 事务结束时状态一定是 SCORED。</p>
 */
@Data
@TableName("mock_paper")
public class MockPaper implements TimedEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 试卷所有者，列表与详情都按它过滤。 */
    private Long userId;

    private String title;

    /** 取值同 question.subject。 */
    private String subject;

    /** 优先抽题的知识点，可为 null。 */
    private Long knowledgePointId;

    private Integer questionCount;

    private BigDecimal totalScore;

    /** CREATED / ANSWERING / SUBMITTED / SCORED。 */
    private String status;

    private BigDecimal score;

    private Integer correctCount;

    private LocalDateTime startedAt;

    private LocalDateTime submittedAt;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}