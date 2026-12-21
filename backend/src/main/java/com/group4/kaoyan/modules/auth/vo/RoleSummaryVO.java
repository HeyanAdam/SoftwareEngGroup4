package com.group4.kaoyan.modules.auth.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 后台角色卡片汇总：角色实体 + 已授权限数 + 绑定用户数。
 *
 * <p>由 {@code RoleMapper.selectRoleSummaries()} 一条聚合 SQL 算出，
 * 替代前端原来的「先查角色、再逐个角色查一次权限码」的降级统计（N+1）。</p>
 */
@Data
public class RoleSummaryVO {

    private Long id;

    /** 内置角色码：STUDENT / SYSTEM_ADMIN */
    private String roleCode;

    private String roleName;

    private String description;

    private Integer status;

    private LocalDateTime createTime;

    /** 已授权限点数，口径与 {@code /admin/roles/{id}/permissions} 返回的权限码条数一致 */
    private Long permissionCount;

    /** 绑定了该角色的用户数（distinct，同一用户不会重复计数） */
    private Long userCount;
}
