-- 操作审计的查询与恢复权限（日志技术分工：审计闭环）
--
-- 背景：sys_audit_log 的查询接口原沿用 admin:user:list，恢复能力则完全没有授权入口。
-- 本次把审计侧拆成两个独立权限码：
--   audit:view    查询操作审计（含变更前/后快照）
--   audit:restore 按审计日志恢复数据（高危写操作，只给系统管理员）
-- 权限字典的代码来源为 PermissionConstants.CATALOG（启动时由 RbacInitializer 幂等补齐），
-- 本迁移负责让已存在的库也能生效：写 sys_permission 行，并给系统管理员、数据审计员授权。

INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('audit:view', '查看操作审计', 'API', 0, NULL, 56),
  ('audit:restore', '按审计日志恢复数据', 'API', 0, NULL, 57)
AS seed
ON DUPLICATE KEY UPDATE
  perm_name = seed.perm_name,
  perm_type = seed.perm_type,
  parent_id = seed.parent_id,
  path = seed.path,
  sort = seed.sort;

-- 系统管理员：查询 + 恢复
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_code IN ('audit:view', 'audit:restore')
WHERE r.role_code = 'SYSTEM_ADMIN';

-- 数据审计员：只给查询，不给恢复（回滚属于管理员决策，不能由审计角色自行执行）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_code = 'audit:view'
WHERE r.role_code = 'DATA_AUDITOR';
