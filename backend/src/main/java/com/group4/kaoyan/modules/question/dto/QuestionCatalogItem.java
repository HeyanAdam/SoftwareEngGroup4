package com.group4.kaoyan.modules.question.dto;

import java.util.List;

/** 学生练习目录条目。只包含公开题面信息，绝不返回答案与解析。 */
public record QuestionCatalogItem(
        Long id,
        String stem,
        String subject,
        String type,
        String difficulty,
        List<QuestionPracticeVO.KnowledgePointBrief> knowledgePoints) {
}
