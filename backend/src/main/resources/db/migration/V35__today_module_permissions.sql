-- ============================================================================
-- V35: 今日页与三条业务线权限码 + 角色授权（所有者：组长）
-- 契约：《契约_今日页与三条业务线_V1.0》§8 权限码
--       《团队执行契约》§6 迁移分配表：V35 由组长维护
-- 原则：幂等（可重复执行），只增不删；权限码字符串与
--       backend/src/main/java/com/group4/kaoyan/common/security/PermissionConstants.java
--       和 frontend/src/shared/constants/permissions.ts 三处必须逐字一致
-- 说明：RbacInitializer 启动时只补「权限字典」和 SYSTEM_ADMIN 的全权授权，
--       不会给已有 STUDENT 角色补新授权，所以学生侧绑定只能靠这条迁移落库。
-- ============================================================================

-- 1) 权限字典（10 条）：sort 70~79 接在数字人（60/61）之后
INSERT INTO sys_permission
  (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES
  ('today:view',           '查看今日页',       'API', 0, NULL, 70),
  ('knowledge-state:view', '查看知识点掌握度', 'API', 0, NULL, 71),
  ('mock:view',            '查看模拟卷',       'API', 0, NULL, 72),
  ('mock:create',          '生成并提交模拟卷', 'API', 0, NULL, 73),
  ('interview:view',       '查看复试训练',     'API', 0, NULL, 74),
  ('interview:create',     '创建复试会话',     'API', 0, NULL, 75),
  ('school:view',          '查看院校与分数线', 'API', 0, NULL, 76),
  ('notice:view',          '查看政策资讯',     'API', 0, NULL, 77),
  ('school:manage',        '维护院校数据',     'API', 0, NULL, 78),
  ('notice:publish',       '发布政策资讯',     'API', 0, NULL, 79)
AS seed
ON DUPLICATE KEY UPDATE
  perm_name = seed.perm_name,
  perm_type = seed.perm_type,
  parent_id = seed.parent_id,
  path = seed.path,
  sort = seed.sort;

-- 2) STUDENT：学生侧 8 条查询/创建权限
--    today:view            → 登录默认落地 /today 的判定依据（甲 access.ts）
--    knowledge-state:view  → /report 掌握度、今日页薄弱知识点（乙）
--    mock:view/create      → 模考列表与交卷（丙）
--    interview:view/create → 复试训练（戊）
--    school:view           → 择校与分数线（丁）
--    notice:view           → 学生通知/资讯（丁）
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p
  ON p.perm_code IN (
    'today:view',
    'knowledge-state:view',
    'mock:view',
    'mock:create',
    'interview:view',
    'interview:create',
    'school:view',
    'notice:view'
  )
WHERE r.role_code = 'STUDENT';

-- 3) SYSTEM_ADMIN：2 条管理权限
--    全权角色在应用启动时会按 PermissionConstants.CATALOG 自动补齐，
--    这里显式绑定是为了「只执行迁移、还没启动应用」的干净库也有完整授权。
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p
  ON p.perm_code IN ('school:manage', 'notice:publish')
WHERE r.role_code = 'SYSTEM_ADMIN';
