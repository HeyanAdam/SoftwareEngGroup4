-- V25：全文搜索基础设施。
-- 只新增搜索历史与 search:read 权限，不改任何既有业务表结构。
-- 索引本身由 ES 管理（版本化索引 + 读写别名），MySQL 不保存 ES 文档副本。

CREATE TABLE IF NOT EXISTS search_history (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    keyword VARCHAR(100) NOT NULL,
    subject_code VARCHAR(20) NULL,
    result_count INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_search_history_user_time (user_id, created_at),
    KEY idx_search_history_keyword_time (keyword, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '全文搜索历史：最近搜索/热门搜索';

INSERT INTO sys_permission (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES ('search:read', '全文搜索', 'API', 0, NULL, 120)
AS seed
ON DUPLICATE KEY UPDATE
  perm_name = seed.perm_name,
  perm_type = seed.perm_type,
  parent_id = seed.parent_id,
  path = seed.path,
  sort = seed.sort;

-- 所有能登录的角色都能搜索；管理端重建由 SearchAdminController 的角色校验负责。
INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT role.id, permission.id
FROM sys_role role
JOIN sys_permission permission
WHERE role.role_code IN ('STUDENT', 'CONTENT_OPERATOR', 'DATA_AUDITOR', 'SYSTEM_ADMIN')
  AND permission.perm_code = 'search:read';
