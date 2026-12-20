// [精读] 所属任务：文件分片与断点续传（file_object 表 Mapper）。
// [精读] 关键查询：selectByOwnerAndHash 是同用户+同内容+同场景的秒传命中查询；selectByOwnerAndKey 用于 complete 幂等找回已完成文件；selectByIdForOwner 做归属校验；logicDelete 是软删除。
package com.group4.kaoyan.modules.file.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.group4.kaoyan.modules.file.entity.FileObject;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface FileObjectMapper {

    int insert(FileObject file);

    FileObject selectByIdForOwner(@Param("id") Long id, @Param("ownerUserId") Long ownerUserId);

    FileObject selectByOwnerAndHash(@Param("ownerUserId") Long ownerUserId,
                                    @Param("sha256") String sha256,
                                    @Param("scene") String scene);

    FileObject selectByOwnerAndKey(@Param("ownerUserId") Long ownerUserId, @Param("objectKey") String objectKey);

    List<FileObject> selectPage(@Param("ownerUserId") Long ownerUserId,
                                @Param("scene") String scene,
                                @Param("offset") int offset,
                                @Param("size") int size);

    long countPage(@Param("ownerUserId") Long ownerUserId, @Param("scene") String scene);

    List<FileObject> selectByIds(@Param("ownerUserId") Long ownerUserId, @Param("ids") List<Long> ids);

    int logicDelete(@Param("id") Long id, @Param("ownerUserId") Long ownerUserId);
}
