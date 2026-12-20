// [精读] 所属任务：文件分片与断点续传（file_upload_part 表 Mapper）。
// [精读] 关键 SQL：upsertPart 依赖唯一键 (session_id, part_number) 幂等写入；selectUploadedNumbers 查已落库分片序号，是计算 missingParts 与合并前查漏的唯一数据来源。
package com.group4.kaoyan.modules.file.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.group4.kaoyan.modules.file.entity.FileUploadPart;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UploadPartMapper {

    /** MySQL UPSERT：唯一键 (session_id, part_number) 冲突时更新分片信息。 */
    int upsertPart(FileUploadPart part);

    FileUploadPart selectBySessionAndNumber(@Param("sessionId") Long sessionId,
                                           @Param("partNumber") Integer partNumber);

    List<FileUploadPart> selectBySession(@Param("sessionId") Long sessionId);

    /** 已确认落库的分片序号，用于断点续传和合并前查漏。 */
    List<Integer> selectUploadedNumbers(@Param("sessionId") Long sessionId);

    int countUploaded(@Param("sessionId") Long sessionId);

    int deleteBySession(@Param("sessionId") Long sessionId);
}
