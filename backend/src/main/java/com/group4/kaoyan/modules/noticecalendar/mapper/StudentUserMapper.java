package com.group4.kaoyan.modules.noticecalendar.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 通知广播的收件人查询：只发给 STUDENT 角色的启用账号。
 *
 * <p>不按「所有用户」广播：管理员不该收到学生侧政策通知，演示账号也不会刷出多余铃铛。</p>
 */
@Mapper
public interface StudentUserMapper {

    @Select("SELECT DISTINCT u.id FROM sys_user u "
            + "JOIN sys_user_role ur ON ur.user_id = u.id "
            + "JOIN sys_role r ON r.id = ur.role_id "
            + "WHERE r.role_code = 'STUDENT' AND u.status = 1")
    List<Long> selectStudentUserIds();
}
