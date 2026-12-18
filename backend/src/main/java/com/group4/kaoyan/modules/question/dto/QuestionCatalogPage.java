package com.group4.kaoyan.modules.question.dto;

import java.util.List;

/** 学生练习目录分页；subjects 始终返回全部可用学科，便于筛选栏稳定展示。 */
public record QuestionCatalogPage(
        List<QuestionCatalogItem> items,
        long total,
        List<String> subjects) {
}
