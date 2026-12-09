-- ============================================================
-- V28: 数字人权限字典 + STUDENT 角色绑定
-- 契约：《AI数字人_成员A_后端与交互能力操作文档》第 5.3 节
-- 说明：RbacInitializer 只补权限字典，不给已有普通角色写新授权，因此绑定不能省
-- ============================================================

-- 权限字典：不存在则插入，已存在则幂等修正元数据
INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('persona:view', '查看数字人伴学', 'API', 0, NULL, 60),
  ('persona:update', '设置数字人和打卡', 'API', 0, NULL, 61)
AS seed
ON DUPLICATE KEY UPDATE
  perm_name = seed.perm_name,
  perm_type = seed.perm_type,
  parent_id = seed.parent_id,
  path = seed.path,
  sort = seed.sort;

-- STUDENT 角色绑定这 2 条权限
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p
  ON p.perm_code IN ('persona:view', 'persona:update')
WHERE r.role_code = 'STUDENT';