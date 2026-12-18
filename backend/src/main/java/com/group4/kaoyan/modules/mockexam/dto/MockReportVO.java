package com.group4.kaoyan.modules.mockexam.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 模考报告，仅在试卷已 SCORED 时随详情返回。
 *
 * <p>按知识点聚合的错题数用于定位薄弱点，deepLink 指向知识点问答页，不按名称聚合。</p>
 */
public record MockReportVO(
        BigDecimal score,
        BigDecimal totalScore,
        Integer correctCount,
        Integer questionCount,
        List<WeakPointVO> weakKnowledgePoints) {

    public MockReportVO {
        weakKnowledgePoints = weakKnowledgePoints == null
                ? List.of() : List.copyOf(weakKnowledgePoints);
    }

    public record WeakPointVO(
            Long knowledgePointId,
            String name,
            Integer wrongCount,
            Integer totalCount,
            DeepLink deepLink) {
    }

    /**
     * 站内跳转描述，字段与前端 {@code shared/deeplink.ts} 的 DeepLink 逐字一致。
     *
     * <p>只给 ID 与路径，前端按白名单校验后跳转，不自行拼接。</p>
     */
    public record DeepLink(String type, Long id, String path) {
    }
}