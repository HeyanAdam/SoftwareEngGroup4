// [精读] 所属任务：文件分片与断点续传（file_upload_session 表 Mapper）。
// [精读] 关键 SQL：tryStartMerging 带状态条件原子更新（只有一个请求能进入 MERGING，防并发重复合并）；selectByIdForUser 保证会话只能被创建者访问；selectExpired 给清理任务查过期 INIT/UPLOADING/FAILED 会话（FAILED 保留的分片也要清理）。
package com.group4.kaoyan.modules.file.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.group4.kaoyan.modules.file.entity.FileUploadSession;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UploadSessionMapper {

    int insert(FileUploadSession session);

    FileUploadSession selectByIdForUser(@Param("id") Long id, @Param("userId") Long userId);

    int updateProgress(@Param("id") Long id,
                       @Param("uploadedCount") Integer uploadedCount,
                       @Param("status") String status);

    /** 抢占合并：只有一个请求能把会话从 INIT/UPLOADING/FAILED 推进到 MERGING（FAILED 保留分片，可重试合并）。 */
    int tryStartMerging(@Param("id") Long id);

    int markCompleted(@Param("id") Long id, @Param("objectKey") String objectKey);

    int updateStatus(@Param("id") Long id, @Param("status") String status);

    /** 过期的 INIT / UPLOADING / FAILED 会话，供清理任务使用。 */
    List<FileUploadSession> selectExpired(@Param("limit") int limit);

    int cancel(@Param("id") Long id);
}
