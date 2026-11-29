package com.group4.kaoyan.modules.knowledge.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("kb_document_chunk")
public class KbDocumentChunk {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long docId;

    private Long kbId;

    private Long userId;

    private Integer chunkIndex;

    /** 同一文档重新解析时用于区分新旧版本 */
    private Integer contentVersion;

    private String content;

    /** Milvus 中的主键，与业务表 id 保持一致，便于双向定位 */
    private Long milvusId;

    private Integer charCount;

    /** 主知识点（契约 7.3）：一个切片只能有一个主知识点 */
    private Long knowledgePointId;

    private Integer pageNo;

    private String chapter;

    private String heading;

    /** DEFINITION / THEOREM / EXAMPLE / EXERCISE / OTHER */
    private String contentType;

    private LocalDateTime createTime;
}
