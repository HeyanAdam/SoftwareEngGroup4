package com.group4.kaoyan.modules.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.system.entity.SysMenu;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface SysMenuMapper extends BaseMapper<SysMenu> {

    @Update("UPDATE sys_menu SET deleted = 1, status = 0, update_time = NOW() "
            + "WHERE id = #{id} AND deleted = 0")
    int logicDelete(@Param("id") Long id);
}
