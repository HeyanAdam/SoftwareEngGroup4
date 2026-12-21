package com.group4.kaoyan.modules.admin.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.stp.StpUtil;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.common.web.RequestContext;
import com.group4.kaoyan.modules.admin.dto.AdminUserVO;
import com.group4.kaoyan.modules.admin.service.AdminService;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.modules.audit.entity.AuditLogRecord;
import com.group4.kaoyan.modules.audit.entity.LoginLog;
import com.group4.kaoyan.modules.audit.service.AuditLogService;
import com.group4.kaoyan.modules.audit.service.LoginLogService;
import com.group4.kaoyan.modules.auth.entity.SysPermission;
import com.group4.kaoyan.modules.auth.entity.SysRole;
import com.group4.kaoyan.modules.auth.vo.RoleSummaryVO;
import com.group4.kaoyan.modules.knowledge.service.KnowledgeService;
import com.group4.kaoyan.modules.user.entity.SysUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 后台：用户 / 角色 / 权限管理（RBAC 的维护入口）。
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final KnowledgeService knowledgeService;
    private final LoginLogService loginLogService;
    private final AuditLogService auditLogService;

    public record StatusReq(@NotNull(message = "状态不能为空") Integer status) {
    }

    public record IdsReq(@NotNull(message = "ID 列表不能为空") List<@NotNull Long> ids) {
    }

    public record RoleCreateReq(
            @NotBlank(message = "角色标识不能为空")
            @Pattern(regexp = "[A-Z][A-Z0-9_]{1,63}", message = "角色标识格式不正确")
            String roleCode,
            @NotBlank(message = "角色名称不能为空")
            @Size(max = 64, message = "角色名称不能超过 64 位")
            String roleName,
            @Size(max = 500, message = "角色说明不能超过 500 字")
            String description) {
    }

    public record RoleUpdateReq(
            @NotBlank(message = "角色名称不能为空")
            @Size(max = 64, message = "角色名称不能超过 64 位")
            String roleName,
            @Size(max = 500, message = "角色说明不能超过 500 字")
            String description) {
    }

    public record PermissionCreateReq(
            @NotBlank(message = "权限标识不能为空")
            @Pattern(regexp = "[a-z][a-z0-9:-]*", message = "权限标识格式不正确")
            String permCode,
            @NotBlank(message = "权限名称不能为空")
            @Size(max = 64, message = "权限名称不能超过 64 位")
            String permName,
            @NotBlank(message = "权限类型不能为空")
            String permType,
            Long parentId,
            @Size(max = 255, message = "路径不能超过 255 位")
            String path,
            Integer sort) {
    }

    public record PermissionUpdateReq(
            @NotBlank(message = "权限名称不能为空")
            @Size(max = 64, message = "权限名称不能超过 64 位")
            String permName,
            @NotBlank(message = "权限类型不能为空")
            String permType,
            Long parentId,
            @Size(max = 255, message = "路径不能超过 255 位")
            String path,
            Integer sort) {
    }

    /**
     * 用户分页列表：参数名与《接口设计文档 V1.1》1.7 节一致（page_num / page_size / status）。
     * keyword 是项目扩展的模糊搜索，不影响文档约定。
     */
    @SaCheckPermission("admin:user:list")
    // 字段级访问审计：这条接口会返回用户邮箱（解密后的），属于"敏感数据被读"，
    // 必须留痕。返回体在切面里会先经 SensitiveTexts.maskJson 脱敏再落库，不会二度泄露。
    @AuditLog(module = "admin", action = "QUERY_USERS", resourceType = "USER")
    @GetMapping("/users")
    public R<R.PageData<AdminUserVO>> users(@RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Integer status,
                                            @RequestParam(name = "page_num", defaultValue = "1") long pageNum,
                                            @RequestParam(name = "page_size", defaultValue = "20") long pageSize) {
        return R.ok(adminService.pageUsers(keyword, status, pageNum, pageSize));
    }

    /** 用户详情：文档 13.2 节登记、此前代码缺失，本次补齐（权限码 admin:user:list）。 */
    @SaCheckPermission("admin:user:list")
    // 同上：单条详情含邮箱等个人信息，读取动作记审计
    @AuditLog(module = "admin", action = "QUERY_USER_DETAIL", resourceType = "USER")
    @GetMapping("/users/{id}")
    public R<AdminUserVO> userDetail(@PathVariable Long id) {
        return R.ok(adminService.userDetail(id));
    }

    @SaCheckPermission("admin:user:update")
    @AuditLog(module = "admin", action = "UPDATE_STATUS", resourceType = "USER", captureBefore = true)
    @PutMapping("/users/{id}/status")
    public R<Void> updateStatus(@PathVariable Long id, @Valid @RequestBody StatusReq req) {
        adminService.updateStatus(id, req.status());
        return R.ok();
    }

    @SaCheckPermission("admin:user:update")
    @AuditLog(module = "admin", action = "ASSIGN_ROLES", resourceType = "USER")
    @PutMapping("/users/{id}/roles")
    public R<Void> assignRoles(@PathVariable Long id, @Valid @RequestBody IdsReq req) {
        adminService.assignRoles(StpUtil.getLoginIdAsLong(), id, req.ids());
        return R.ok();
    }

    @SaCheckPermission("admin:user:list")
    @GetMapping("/users/{id}/roles")
    public R<List<SysRole>> userRoles(@PathVariable Long id) {
        return R.ok(adminService.rolesOfUser(id));
    }

    @SaCheckPermission("admin:role:list")
    @GetMapping("/roles")
    public R<List<SysRole>> roles() {
        return R.ok(adminService.listRoles());
    }

    /**
     * 角色卡片汇总：角色实体 + 已授权限数 + 绑定用户数，供后台角色页一次渲染。
     *
     * <p>权限数口径与 {@code GET /admin/roles/{id}/permissions} 的条数一致，
     * 绑定人数是 distinct 用户数。必须在 {@code /roles/{id}} 系列之前声明不冲突
     * （这里没有 GET /roles/{id}），但保持与 {@code /roles} 相邻便于对照。</p>
     */
    @SaCheckPermission("admin:role:list")
    @GetMapping("/roles/summary")
    public R<List<RoleSummaryVO>> roleSummaries() {
        return R.ok(adminService.listRoleSummaries());
    }

    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "UPDATE_ROLE", resourceType = "ROLE", captureBefore = true)
    @PutMapping("/roles/{id}")
    public R<SysRole> updateRole(@PathVariable Long id, @Valid @RequestBody RoleUpdateReq req) {
        return R.ok(adminService.updateRole(id, req.roleName(), req.description()));
    }

    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "DELETE_ROLE", resourceType = "ROLE")
    @DeleteMapping("/roles/{id}")
    public R<Void> deleteRole(@PathVariable Long id) {
        adminService.deleteRole(id);
        return R.ok();
    }

    @SaCheckPermission("admin:user:update")
    @AuditLog(module = "admin", action = "BIND_ROLE", resourceType = "USER")
    @PostMapping("/users/{userId}/roles/{roleId}")
    public R<Void> bindRole(@PathVariable Long userId, @PathVariable Long roleId) {
        adminService.bindRole(userId, roleId);
        return R.ok();
    }

    @SaCheckPermission("admin:user:update")
    @AuditLog(module = "admin", action = "UNBIND_ROLE", resourceType = "USER")
    @DeleteMapping("/users/{userId}/roles/{roleId}")
    public R<Void> unbindRole(@PathVariable Long userId, @PathVariable Long roleId) {
        adminService.unbindRole(StpUtil.getLoginIdAsLong(), userId, roleId);
        return R.ok();
    }

    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "CREATE_ROLE", resourceType = "ROLE")
    @PostMapping("/roles")
    public R<SysRole> createRole(@Valid @RequestBody RoleCreateReq req) {
        return R.ok(adminService.createRole(req.roleCode(), req.roleName(), req.description()));
    }

    @SaCheckPermission("admin:role:list")
    @GetMapping("/permissions")
    public R<List<SysPermission>> permissions() {
        return R.ok(adminService.listPermissions());
    }

    /** 新增权限点（R3 权限点增删改）。 */
    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "CREATE_PERMISSION", resourceType = "PERMISSION")
    @PostMapping("/permissions")
    public R<SysPermission> createPermission(@Valid @RequestBody PermissionCreateReq req) {
        return R.ok(adminService.createPermission(req.permCode(), req.permName(), req.permType(),
                req.parentId(), req.path(), req.sort()));
    }

    /** 编辑权限点：permCode 不可改。 */
    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "UPDATE_PERMISSION", resourceType = "PERMISSION", captureBefore = true)
    @PutMapping("/permissions/{id}")
    public R<SysPermission> updatePermission(@PathVariable Long id, @Valid @RequestBody PermissionUpdateReq req) {
        return R.ok(adminService.updatePermission(id, req.permName(), req.permType(),
                req.parentId(), req.path(), req.sort()));
    }

    /** 删除权限点：先解除角色授权关系，再删本体。 */
    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "DELETE_PERMISSION", resourceType = "PERMISSION")
    @DeleteMapping("/permissions/{id}")
    public R<Void> deletePermission(@PathVariable Long id) {
        adminService.deletePermission(id);
        return R.ok();
    }

    @SaCheckPermission("admin:role:list")
    @GetMapping("/roles/{id}/permissions")
    public R<List<String>> rolePermissions(@PathVariable Long id) {
        return R.ok(adminService.permissionCodesOfRole(id));
    }

    @SaCheckPermission("admin:role:update")
    @AuditLog(module = "admin", action = "ASSIGN_PERMISSIONS", resourceType = "ROLE")
    @PutMapping("/roles/{id}/permissions")
    public R<Void> assignPermissions(@PathVariable Long id, @Valid @RequestBody IdsReq req) {
        adminService.assignPermissions(id, req.ids());
        return R.ok();
    }

    /**
     * 向量库维护：重建某个知识库的全部向量（清空旧切片/向量后重新入队）。
     * 只有持有 admin:vector:manage 的管理员能调用，普通用户没有任何向量写入口。
     */
    @SaCheckPermission("admin:vector:manage")
    @AuditLog(module = "admin", action = "REINDEX_VECTOR", resourceType = "KNOWLEDGE_BASE")
    @PostMapping("/vector/reindex/{kbId}")
    public R<Integer> reindex(@PathVariable Long kbId) {
        return R.ok(knowledgeService.reindexKnowledgeBase(kbId));
    }

    /** 登录日志排查入口：按账号查最近记录。 */
    @SaCheckPermission("admin:user:list")
    @GetMapping("/login-logs")
    public R<List<LoginLog>> loginLogs(@RequestParam(required = false) String account,
                                       @RequestParam(defaultValue = "20") int limit) {
        return R.ok(loginLogService.recent(account, limit));
    }

    /**
     * 操作审计查询入口：按模块、动作、资源、requestId 筛选，分页返回 sys_audit_log 记录。
     *
     * 数据来源为数据库表，与 logback 输出的运行日志文件相互独立：
     * 前者记录「谁做了什么」，后者记录「程序执行过程」，两者靠 requestId 对齐。
     *
     * 权限为 audit:view（审计侧只读权限），与用户管理权限分开授权。
     */
    @SaCheckPermission(PermissionConstants.AUDIT_VIEW)
    @GetMapping("/audit-logs")
    public R<R.PageData<AuditLogRecord>> auditLogs(
            @RequestParam(required = false) String module,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) String resourceId,
            @RequestParam(required = false) String requestId,
            @RequestParam(name = "page_num", defaultValue = "1") long pageNum,
            @RequestParam(name = "page_size", defaultValue = "20") long pageSize) {
        long total = auditLogService.count(module, action, resourceType, resourceId, requestId, null, null);
        List<AuditLogRecord> list = auditLogService.query(module, action, resourceType, resourceId, requestId,
                null, null, pageNum, pageSize);
        return R.ok(R.PageData.of(total, list, pageNum, pageSize));
    }

    /** 按日志恢复的返回体：告诉页面回滚了哪一行、哪些列。 */
    public record AuditRestoreResult(Long auditId, String resourceType, String resourceId,
                                     List<String> restoredColumns) {
    }

    /**
     * 按一条审计日志恢复数据：取该记录的 before_json，回写目标单行。
     *
     * <p>这是全系统唯一的数据回滚入口，单独用 audit:restore 授权，与只读的 audit:view
     * 区分开（只读角色不能自己回滚）。恢复动作本身也会再写一条 action=RESTORE_BY_LOG 的审计，
     * 保证「回滚」同样可追溯。</p>
     */
    @SaCheckPermission(PermissionConstants.AUDIT_RESTORE)
    @PostMapping("/audit-logs/{id}/restore")
    public R<AuditRestoreResult> restoreByAuditLog(@PathVariable Long id) {
        Long operatorId = StpUtil.getLoginIdAsLong();
        AuditLogService.RestoreOutcome outcome = auditLogService.restore(id, operatorId,
                RequestContext.clientIp(), RequestContext.requestId());
        return R.ok(new AuditRestoreResult(id, outcome.resourceType(), outcome.resourceId(),
                outcome.restoredColumns()));
    }
}
