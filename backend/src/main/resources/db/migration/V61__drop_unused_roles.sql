-- V61：精简内置角色为 SYSTEM_ADMIN / STUDENT，移除内容运营（CONTENT_OPERATOR）与数据审计员（DATA_AUDITOR）。
--
-- 背景：系统实际只使用学生与系统管理员两类角色；被移除的两个角色所持权限本就由系统管理员全权持有，
-- 不存在能力丢失。其用户绑定一并解绑，如需后台权限由管理员在「用户管理」页重新分配，不在这里直接提权。
--
-- 顺序：先解角色-权限绑定，再解用户-角色绑定，最后删角色本体，避免外键/悬挂引用。

DELETE rp
FROM sys_role_permission rp
JOIN sys_role r ON r.id = rp.role_id
WHERE r.role_code IN ('CONTENT_OPERATOR', 'DATA_AUDITOR');

DELETE ur
FROM sys_user_role ur
JOIN sys_role r ON r.id = ur.role_id
WHERE r.role_code IN ('CONTENT_OPERATOR', 'DATA_AUDITOR');

DELETE FROM sys_role
WHERE role_code IN ('CONTENT_OPERATOR', 'DATA_AUDITOR');
