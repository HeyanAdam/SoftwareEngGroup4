-- V62：后台入口改为「按后台能力判定」，不再写死 admin:user:list / admin:role:list。
--
-- 背景：学生端侧栏的「管理后台」入口（menu_key = user-admin-entry）原来只认
-- admin:user:list 与 admin:role:list 两个权限码。管理员在后台把 kb:view（知识库）
-- 这类非 admin: 前缀的后台能力授予 STUDENT 角色后，学生虽然拿到了权限，
-- 却因为没有这两个码而看不到入口，知识库页面等于拿不到。
--
-- 口径调整：
--   1) 菜单 permission_codes 支持哨兵 admin:*，含义是「具备任意后台能力即可见」；
--      后端由 MenuService.hasAdminConsoleAccess 统一解释：任意 admin:* 权限，
--      或持有任一 ADMIN 范围菜单要求的权限码（kb:view、notice:publish、school:manage 等）。
--   2) 入口路径从 /admin/dashboard 改为 /admin：只被授予 kb:view 的账号进不了数据大屏，
--      落到 /admin 后由前端按后台菜单挑第一个有权的页面（例如知识库），避免直接 403。
--
-- 幂等：按 menu_key 更新，重复执行结果一致；行不存在时不会有副作用。

UPDATE sys_menu
   SET permission_codes = 'admin:*',
       path             = '/admin',
       update_time      = CURRENT_TIMESTAMP
 WHERE menu_key = 'user-admin-entry'
   AND deleted = 0;
