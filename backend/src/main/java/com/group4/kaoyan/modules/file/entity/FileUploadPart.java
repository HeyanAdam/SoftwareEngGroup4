// [精读] 所属任务：文件分片与断点续传（分片记录实体，表 file_upload_part）。
// [精读] 字段要点：唯一键 (session_id, part_number)，重复上传同一片走 MySQL UPSERT 覆盖（所以补片/重试天然幂等）；objectKey 指向 MinIO 里的分片对象（前缀/pN）；partHash 只是记录前端上报的哈希，后端不做校验。
package com.group4.kaoyan.modules.file.entity;

import com.group4.kaoyan.common.mybatis.TimedEntity;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 上传分片（file_upload_part）。唯一键 (session_id, part_number)。
 */
@Data
public class FileUploadPart implements TimedEntity {

    public static final String STATUS_UPLOADED = "UPLOADED";
    public static final String STATUS_FAILED = "FAILED";

    private Long id;
    private Long sessionId;
    private Integer partNumber;
    private Integer partSize;
    private String partHash;
    private String bucketName;
    private String objectKey;
    private String status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
