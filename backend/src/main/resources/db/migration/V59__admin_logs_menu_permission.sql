-- 日志审计菜单的权限码对齐（审计查询接口已从 admin:user:list 拆到 audit:view）
--
-- 为什么不在 V54 里直接改：「日志审计」菜单由 V54 插入，而 V54 已在既有库里执行过。
-- application.yml 开启了 validate-on-migrate，改动已执行迁移的内容会让 checksum 校验失败，
-- 老库启动直接报错。因此这里用一条新的 UPDATE 迁移同步权限码。
--
-- 为什么两个码并列而不是只留 audit:view：
--   1) MenuService.allowed() 按逗号拆分后 anyMatch，任一命中即显示菜单，并列不会让任何角色丢菜单；
--   2) 同一页面的「登录日志」页签仍调用 GET /api/v1/admin/login-logs，该接口只认 admin:user:list，
--      只留 audit:view 会出现"看得见菜单、点进登录日志 403"。
-- 按唯一键 menu_key 定位，语句可重复执行（幂等）。

UPDATE sys_menu
SET permission_codes = 'admin:user:list,audit:view'
WHERE menu_key = 'admin-logs';
