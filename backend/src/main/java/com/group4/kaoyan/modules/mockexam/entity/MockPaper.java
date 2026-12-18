package com.group4.kaoyan.modules.mockexam.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 学生生成的一份模拟卷。 */
@Data
@TableName("mock_paper")
public class MockPaper {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String title;
    private String subject;
    private Long knowledgePointId;
    private Integer questionCount;
    private BigDecimal totalScore;
    private BigDecimal score;
    private String status;
    private LocalDateTime submittedAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
