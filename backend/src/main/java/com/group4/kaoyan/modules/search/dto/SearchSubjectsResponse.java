package com.group4.kaoyan.modules.search.dto;

import java.util.List;

/** 搜索页“按科目浏览”的数据源：只由后端声明知识库到底收录了哪些科目。 */
public record SearchSubjectsResponse(List<SubjectOption> subjects) {

    public record SubjectOption(String code, String name, long documentCount) {
    }
}
