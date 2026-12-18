package com.group4.kaoyan.modules.mockexam.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 试卷题目明细（V48 mock_paper_question）。
 *
 * <p>correct 为三态：null 未判分、0 答错、1 答对；用 0 兜底会让报告页
 * 把「未作答」显示成「答错」。</p>
 */
@Data
@TableName("mock_paper_question")
public class MockPaperQuestion {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long paperId;

    private Long questionId;

    /** 卷内顺序，从 1 开始。 */
    private Integer seq;

    /** 本题分值。 */
    private BigDecimal score;

    private String userAnswer;

    private Integer correct;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}