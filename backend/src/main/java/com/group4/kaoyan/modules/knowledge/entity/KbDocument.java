package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文档：原始二进制存 MinIO(objectKey)，解析出的全文持久化在 rawText 字段。
 */
@Data
@TableName("kb_document")
public class KbDocument {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long kbId;

    private Long userId;

    private String originalFilename;

    private String fileExt;

    private Long fileSize;

    private String objectKey;

    /** 解析后的纯文本全文（LONGTEXT） */
    private String rawText;

    private String contentHash;

    private Integer chunkCount;

    /** UPLOADED / PARSING / SPLITTING / EMBEDDING / READY / FAILED */
    private String status;

    private String errorMsg;

    /** 科目：数学一（契约 7.2） */
    private String subject;

    /** SYLLABUS / TEXTBOOK / LECTURE / KNOWLEDGE_CARD / PAST_EXAM / OTHER */
    private String docType;

    private String sourceName;

    private String sourceUrl;

    /** OFFICIAL / UNIVERSITY / TEAM_REVIEWED / PERSONAL */
    private String authority;

    private Integer examYear;

    /** DRAFT / PUBLISHED / ARCHIVED：READY 不等于可检索，只有 PUBLISHED 参与学生答疑 */
    private String publishStatus;

    /** 当前对外服务的切片版本；0 表示还没有已发布版本 */
    private Integer activeContentVersion;

    /** 最近一次处理生成的切片版本 */
    private Integer processingContentVersion;

    /** 已通过检索测试的切片版本 */
    private Integer retrievalTestVersion;

    private LocalDateTime retrievalTestTime;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
