// [精读] 所属任务：文件分片与断点续传（文件元数据实体，表 file_object）。
// [精读] 字段要点：ownerUserId 归属人（所有查询都带它做越权校验）；scene 文件场景；objectKey 是 MinIO 里的正式对象键；sha256 是秒传键；status 只有 READY 才能下载/复用；deleted=1 为逻辑删除（delete 方法还会删 MinIO 对象）。
package com.group4.kaoyan.modules.file.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 文件对象元数据（file_object）。文件本体在 MinIO，库里只存元数据。
 */
@Data
public class FileObject implements TimedEntity {

    private Long id;
    private Long ownerUserId;
    /** AVATAR / QUESTION_IMAGE / STUDY_MATERIAL / KNOWLEDGE_DOCUMENT / CHAT_ATTACHMENT */
    private String scene;
    private String bucketName;
    private String objectKey;
    private String originalFilename;
    private String fileExt;
    private String contentType;
    private Long fileSize;
    private String sha256;
    /** READY / FAILED */
    private String status;
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
