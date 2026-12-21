package com.group4.kaoyan.modules.admin.service;

import com.group4.kaoyan.common.BizException;
import com.group4.kaoyan.common.cache.CacheEvictSupport;
import com.group4.kaoyan.common.cache.PermissionDictionaryCache;
import com.group4.kaoyan.common.security.AccountStatusGuard;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.security.RbacSnapshotCache;
import com.group4.kaoyan.common.security.RoleConstants;
import com.group4.kaoyan.modules.auth.entity.SysPermission;
import com.group4.kaoyan.modules.auth.entity.SysRole;
import com.group4.kaoyan.modules.auth.mapper.PermissionMapper;
import com.group4.kaoyan.modules.auth.mapper.RoleMapper;
import com.group4.kaoyan.modules.auth.vo.RoleSummaryVO;
import com.group4.kaoyan.modules.user.entity.SysUser;
import com.group4.kaoyan.modules.user.mapper.UserMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * P2 任务 6：唯一管理员保护与内置角色保护的单元测试。
 */
@DisplayName("P2-后台角色安全约束")
class AdminServiceTest {

    private final UserMapper userMapper = mock(UserMapper.class);
    private final RoleMapper roleMapper = mock(RoleMapper.class);
    private final PermissionMapper permissionMapper = mock(PermissionMapper.class);
    private final RbacSnapshotCache cache = mock(RbacSnapshotCache.class);
    private final AccountStatusGuard accountStatusGuard = mock(AccountStatusGuard.class);
    private final PermissionDictionaryCache permissionDictionaryCache = mock(PermissionDictionaryCache.class);
    private final CacheEvictSupport cacheEvictSupport = mock(CacheEvictSupport.class);
    private final AdminService service =
            new AdminService(userMapper, roleMapper, permissionMapper, cache, accountStatusGuard,
                    permissionDictionaryCache, cacheEvictSupport);

    private SysRole role(long id, String code) {
        SysRole r = new SysRole();
        r.setId(id);
        r.setRoleCode(code);
        r.setRoleName(code);
        r.setStatus(1);
        return r;
    }

    @Test
    @DisplayName("唯一管理员：解绑管理员角色被拒绝")
    void cannotUnbindLastAdmin() {
        SysRole admin = role(1L, RoleConstants.SYSTEM_ADMIN);
        when(roleMapper.selectById(1L)).thenReturn(admin);
        when(roleMapper.selectRoleCodesByUserId(9L)).thenReturn(List.of(RoleConstants.SYSTEM_ADMIN));
        when(roleMapper.countUsersWithRoleCode(RoleConstants.SYSTEM_ADMIN)).thenReturn(1L);

        BizException e = assertThrows(BizException.class, () -> service.unbindRole(8L, 9L, 1L));
        assertTrue(e.getMessage().contains("唯一的系统管理员"));
    }

    @Test
    @DisplayName("非唯一管理员：解绑放行，并失效该用户快照")
    void canUnbindWhenMoreThanOneAdmin() {
        SysRole admin = role(1L, RoleConstants.SYSTEM_ADMIN);
        when(roleMapper.selectById(1L)).thenReturn(admin);
        when(roleMapper.selectRoleCodesByUserId(9L)).thenReturn(List.of(RoleConstants.SYSTEM_ADMIN));
        when(roleMapper.countUsersWithRoleCode(RoleConstants.SYSTEM_ADMIN)).thenReturn(2L);

        service.unbindRole(8L, 9L, 1L);
    }

    @Test
    @DisplayName("整体替换角色时不能把最后一个管理员降权")
    void cannotDowngradeLastAdmin() {
        SysUser user = new SysUser();
        user.setId(9L);
        user.setUsername("admin01");
        when(userMapper.selectById(9L)).thenReturn(user);
        when(roleMapper.selectRoleCodesByUserId(anyLong())).thenReturn(List.of(RoleConstants.SYSTEM_ADMIN));
        when(roleMapper.countUsersWithRoleCode(RoleConstants.SYSTEM_ADMIN)).thenReturn(1L);

        BizException e = assertThrows(BizException.class,
                () -> service.assignRoles(8L, 9L, List.of(2L)));
        assertTrue(e.getMessage().contains("唯一的系统管理员"));
    }

    @Test
    @DisplayName("当前操作者不能移除自己的系统管理员角色")
    void cannotRemoveOwnAdminRole() {
        SysUser user = new SysUser();
        user.setId(9L);
        user.setUsername("admin01");
        when(userMapper.selectById(9L)).thenReturn(user);
        when(roleMapper.selectRoleCodesByUserId(9L)).thenReturn(List.of(RoleConstants.SYSTEM_ADMIN));
        when(roleMapper.selectById(2L)).thenReturn(role(2L, RoleConstants.STUDENT));
        when(roleMapper.countUsersWithRoleCode(RoleConstants.SYSTEM_ADMIN)).thenReturn(2L);

        BizException e = assertThrows(BizException.class,
                () -> service.assignRoles(9L, 9L, List.of(2L)));
        assertTrue(e.getMessage().contains("不能移除自己的系统管理员角色"));
    }

    @Test
    @DisplayName("内置角色不允许删除")
    void cannotDeleteBuiltinRole() {
        when(roleMapper.selectById(3L)).thenReturn(role(3L, RoleConstants.STUDENT));

        BizException e = assertThrows(BizException.class, () -> service.deleteRole(3L));
        assertTrue(e.getMessage().contains("内置角色"));
    }

    @Test
    @DisplayName("仍有用户绑定的角色不允许删除")
    void cannotDeleteBoundRole() {
        when(roleMapper.selectById(4L)).thenReturn(role(4L, "CUSTOM_ROLE"));
        when(roleMapper.countUsersWithRoleCode("CUSTOM_ROLE")).thenReturn(3L);

        BizException e = assertThrows(BizException.class, () -> service.deleteRole(4L));
        assertTrue(e.getMessage().contains("仍有用户绑定"));
    }

    @Test
    @DisplayName("系统管理员授权可改：去掉 admin:role:update 被拒绝，避免后台再也改不回来")
    void adminRoleMustKeepRoleUpdatePermission() {
        when(roleMapper.selectById(1L)).thenReturn(role(1L, RoleConstants.SYSTEM_ADMIN));
        when(permissionMapper.selectBatchIds(List.of(100L, 101L)))
                .thenReturn(List.of(permission(100L, PermissionConstants.ADMIN_USER_LIST),
                        permission(101L, PermissionConstants.KB_VIEW)));

        BizException e = assertThrows(BizException.class,
                () -> service.assignPermissions(1L, List.of(100L, 101L)));
        assertTrue(e.getMessage().contains("admin:role:update"));
    }

    @Test
    @DisplayName("系统管理员授权可改：保留 admin:role:update 时按提交结果覆盖，并失效快照")
    void adminRoleAcceptsEditablePermissionSet() {
        when(roleMapper.selectById(1L)).thenReturn(role(1L, RoleConstants.SYSTEM_ADMIN));
        when(permissionMapper.selectBatchIds(List.of(102L, 103L)))
                .thenReturn(List.of(permission(102L, PermissionConstants.ADMIN_ROLE_UPDATE),
                        permission(103L, PermissionConstants.KB_VIEW)));

        service.assignPermissions(1L, List.of(102L, 103L));

        verify(permissionMapper).unbindRolePermissions(1L);
        verify(permissionMapper).bindRolePermission(1L, 102L);
        verify(permissionMapper).bindRolePermission(1L, 103L);
        verify(cache).evictByRoleId(1L);
    }

    @Test
    @DisplayName("普通角色可改：不要求保留任何 admin 权限")
    void customRoleHasNoPermissionGuard() {
        when(roleMapper.selectById(5L)).thenReturn(role(5L, "CUSTOM_ROLE"));

        service.assignPermissions(5L, List.of(103L));

        verify(permissionMapper).unbindRolePermissions(5L);
        verify(permissionMapper).bindRolePermission(5L, 103L);
    }

    @Test
    @DisplayName("角色卡片汇总：直接走聚合查询，不再逐角色查权限码（无 N+1）")
    void roleSummariesUseSingleAggregateQuery() {
        RoleSummaryVO student = new RoleSummaryVO();
        student.setId(1L);
        student.setRoleCode(RoleConstants.STUDENT);
        student.setPermissionCount(24L);
        student.setUserCount(2L);
        when(roleMapper.selectRoleSummaries()).thenReturn(List.of(student));

        List<RoleSummaryVO> summaries = service.listRoleSummaries();

        assertEquals(1, summaries.size());
        assertEquals(24L, summaries.get(0).getPermissionCount());
        assertEquals(2L, summaries.get(0).getUserCount());
        // 权限数来自聚合 SQL 的 COUNT，不允许再退化成逐角色查权限码
        verify(permissionMapper, never()).selectPermCodesByRoleId(anyLong());
        verify(roleMapper, never()).selectList(any());
    }

    private SysPermission permission(long id, String code) {
        SysPermission p = new SysPermission();
        p.setId(id);
        p.setPermCode(code);
        return p;
    }
}
