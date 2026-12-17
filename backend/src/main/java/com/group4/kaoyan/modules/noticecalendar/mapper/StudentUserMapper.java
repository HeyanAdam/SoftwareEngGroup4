package com.group4.kaoyan.modules.noticecalendar.mapper;

import com.group4.kaoyan.modules.noticecalendar.dto.StudentExamYear;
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

    /**
     * 学生 + 备考年份（取该用户最大的 exam_year）。
     *
     * <p>考试节点提醒要按用户考试年份过滤：手册 10.1 要求「根据用户考试日期生成提醒」，
     * 2027 的预报名日程推给 2028 届学生就是错年份。没有填目标的用户 examYear 为 null，
     * 由调用方决定是否跳过。</p>
     */
    @Select("SELECT u.id AS userId, MAX(g.exam_year) AS examYear "
            + "FROM sys_user u "
            + "JOIN sys_user_role ur ON ur.user_id = u.id "
            + "JOIN sys_role r ON r.id = ur.role_id "
            + "LEFT JOIN user_study_goal g ON g.user_id = u.id AND g.deleted = 0 "
            + "WHERE r.role_code = 'STUDENT' AND u.status = 1 "
            + "GROUP BY u.id")
    List<StudentExamYear> selectStudentExamYears();
}
