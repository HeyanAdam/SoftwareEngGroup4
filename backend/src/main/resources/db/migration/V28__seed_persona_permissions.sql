-- ============================================================
-- V28: 数字人权限字典 + STUDENT 角色绑定
-- 后端 A 统一维护，其他成员不直接改此文件
-- ============================================================

-- 权限字典：不存在则插入，已存在则幂等修正元数据
INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('persona:view', '查看数字人配置与伴学概览', 'API', 0, NULL, 121),
  ('persona:update', '修改数字人配置与每日打卡', 'API', 0, NULL, 122)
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