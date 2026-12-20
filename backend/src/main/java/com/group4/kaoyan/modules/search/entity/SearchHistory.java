// [精读] 所属任务：全文检索（搜索历史实体，表 search_history，迁移 V25）。
// [精读] 字段：userId 用户；keyword 关键词（最长 100）；subjectCode 当时筛选科目（可空）；resultCount 该次搜索命中数；createdAt 时间。只有写入方 SearchService/SearchHistoryService，读取方见 mapper 的 recent/hot 查询（当前 getSuggestions 已不混入历史）。
package com.group4.kaoyan.modules.search.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("search_history")
public class SearchHistory {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;
    private String keyword;
    private String subjectCode;
    private Integer resultCount;
    private LocalDateTime createdAt;
}
