// [精读] 所属任务：文件分片与断点续传（上传会话实体，表 file_upload_session）。
// [精读] 状态流转：INIT → UPLOADING → MERGING → COMPLETED；失败可置 FAILED，用户取消置 CANCELLED；只有 INIT/UPLOADING 允许传分片和取消。
// [精读] 字段要点：objectKey 在会话未完成时存的是分片临时前缀 tmp/{scene}/{userId}/{uuid}，合并成功后替换为正式对象键；partSize/partCount 在 init 时算好，分片校验以此为准；uploadedParts/missingParts 是响应临时字段不映射数据库列；expiresAt 默认 24 小时。
package com.group4.kaoyan.modules.file.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 大文件上传会话（file_upload_session）。
 * 状态：INIT / UPLOADING / MERGING / COMPLETED / FAILED / CANCELLED。
 */
@Data
public class FileUploadSession implements TimedEntity {

    public static final String STATUS_INIT = "INIT";
    public static final String STATUS_UPLOADING = "UPLOADING";
    public static final String STATUS_COMPLETED = "COMPLETED";
    public static final String STATUS_FAILED = "FAILED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    private Long id;
    private Long userId;
    private String originalFilename;
    private Long fileSize;
    private String contentType;
    private String fileHash;
    private Integer partSize;
    private Integer partCount;
    private Integer uploadedCount;
    /** 已确认落库的分片序号，仅用于接口响应，不映射数据库列。 */
    private List<Integer> uploadedParts;
    /** 尚未确认落库的分片序号，仅用于接口响应，不映射数据库列。 */
    private List<Integer> missingParts;
    private String bucketName;
    private String objectKey;
    private String status;
    private LocalDateTime expiresAt;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
