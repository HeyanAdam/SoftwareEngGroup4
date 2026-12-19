package com.group4.kaoyan.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.system.entity.SysDictItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysDictItemMapper extends BaseMapper<SysDictItem> {

    @Update("UPDATE sys_dict_item SET deleted = 1, status = 0, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0")
    int logicDelete(@Param("id") Long id);

    @Update("UPDATE sys_dict_item SET deleted = 1, status = 0, update_time = NOW() "
            + "WHERE dict_type = #{dictType} AND deleted = 0")
    int logicDeleteByType(@Param("dictType") String dictType);

    @Update("UPDATE sys_dict_item SET dict_type = #{newType}, update_time = NOW() "
            + "WHERE dict_type = #{oldType} AND deleted = 0")
    int renameType(@Param("oldType") String oldType, @Param("newType") String newType);
}
