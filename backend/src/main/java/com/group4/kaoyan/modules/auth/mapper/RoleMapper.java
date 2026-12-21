package com.group4.kaoyan.modules.auth.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.auth.entity.SysRole;
import com.group4.kaoyan.modules.auth.vo.RoleSummaryVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RoleMapper extends BaseMapper<SysRole> {

    /** 用户已绑定的角色（只取启用状态的角色，停用角色不参与鉴权）。 */
    @Select("SELECT r.* FROM sys_role r JOIN sys_user_role ur ON r.id = ur.role_id "
            + "WHERE ur.user_id = #{userId} AND r.status = 1")
    List<SysRole> selectByUserId(@Param("userId") Long userId);

    /** 用户的角色码（只取启用状态的角色，停用角色不给权限）。 */
    @Select("SELECT r.role_code FROM sys_role r JOIN sys_user_role ur ON r.id = ur.role_id "
            + "WHERE ur.user_id = #{userId} AND r.status = 1")
    List<String> selectRoleCodesByUserId(@Param("userId") Long userId);

    @Insert("INSERT IGNORE INTO sys_user_role(user_id, role_id) VALUES(#{userId}, #{roleId})")
    int bindUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);

    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    int unbindUserRoles(@Param("userId") Long userId);

    /** 解除某用户与某个角色的绑定（单个角色，后台「解绑」用） */
    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId} AND role_id = #{roleId}")
    int unbindUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);

    /** 某用户是否已绑定某角色（绑定前判重，避免重复绑定） */
    @Select("SELECT COUNT(*) FROM sys_user_role WHERE user_id = #{userId} AND role_id = #{roleId}")
    long countUserRole(@Param("userId") Long userId, @Param("roleId") Long roleId);

    /** 某个角色下有多少个用户（用于判断“系统里还没有管理员”） */
    @Select("SELECT COUNT(DISTINCT ur.user_id) FROM sys_user_role ur "
            + "JOIN sys_role r ON r.id = ur.role_id WHERE r.role_code = #{roleCode}")
    long countUsersWithRoleCode(@Param("roleCode") String roleCode);

    /** 某个角色绑定了哪些用户（旧角色码迁移用） */
    @Select("SELECT DISTINCT ur.user_id FROM sys_user_role ur WHERE ur.role_id = #{roleId}")
    List<Long> selectUserIdsByRoleId(@Param("roleId") Long roleId);

    /**
     * 后台角色卡片汇总：一条 SQL 同时算出「已授权限数」和「绑定用户数」。
     *
     * <p>角色 → 权限、角色 → 用户是两张独立的多对多关联表，同时 LEFT JOIN 会产生
     * 笛卡尔积，所以两个计数都必须用 {@code COUNT(DISTINCT ...)}。</p>
     *
     * <p>权限数联查 sys_permission 而不是直接数 sys_role_permission：
     * 残留的授权关系行（权限点已被删除）不应该计入，这样数字才和角色详情抽屉里
     * 实际看到的权限码条数一致。</p>
     */
    @Select("SELECT r.id, r.role_code, r.role_name, r.description, r.status, r.create_time, "
            + "COUNT(DISTINCT p.id) AS permission_count, "
            + "COUNT(DISTINCT ur.user_id) AS user_count "
            + "FROM sys_role r "
            + "LEFT JOIN sys_role_permission rp ON rp.role_id = r.id "
            + "LEFT JOIN sys_permission p ON p.id = rp.permission_id "
            + "LEFT JOIN sys_user_role ur ON ur.role_id = r.id "
            + "GROUP BY r.id "
            + "ORDER BY r.id ASC")
    List<RoleSummaryVO> selectRoleSummaries();

    /** 解除某个角色上的全部用户绑定（旧角色码迁移用） */
    @Delete("DELETE FROM sys_user_role WHERE role_id = #{roleId}")
    int unbindUsersByRoleId(@Param("roleId") Long roleId);
}
