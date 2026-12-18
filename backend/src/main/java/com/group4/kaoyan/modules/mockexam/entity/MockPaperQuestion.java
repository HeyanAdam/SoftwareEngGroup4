package com.group4.kaoyan.modules.mockexam.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 模拟卷中的一道题及该用户在本次模考中的作答。 */
@Data
@TableName("mock_paper_question")
public class MockPaperQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long paperId;
    private Long questionId;
    private Integer seq;
    private BigDecimal score;
    private String userAnswer;
    private Boolean correct;
    private LocalDateTime answeredAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
