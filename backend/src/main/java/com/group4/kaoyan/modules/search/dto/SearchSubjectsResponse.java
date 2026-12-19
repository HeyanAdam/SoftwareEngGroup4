// [精读] 所属任务：全文检索（科目列表响应 DTO）。
// [精读] 作用：按科目浏览的数据源；documentCount 是已发布且有 active 版本的资料文档数，前端据此决定科目入口是否可点（0 则置灰）。
package com.group4.kaoyan.modules.search.dto;

import java.util.List;

/** 搜索页“按科目浏览”的数据源：只由后端声明知识库到底收录了哪些科目。 */
public record SearchSubjectsResponse(List<SubjectOption> subjects) {

    public record SubjectOption(String code, String name, long documentCount) {
    }
}
