CREATE TABLE IF NOT EXISTS sys_menu (
  id               BIGINT PRIMARY KEY AUTO_INCREMENT,
  parent_id        BIGINT       NULL,
  menu_key         VARCHAR(64)  NOT NULL,
  title            VARCHAR(64)  NOT NULL,
  path             VARCHAR(255) NULL,
  component        VARCHAR(128) NULL COMMENT '前端组件注册键；分组节点为空',
  icon             VARCHAR(64)  NULL,
  menu_type        VARCHAR(16)  NOT NULL DEFAULT 'MENU' COMMENT 'GROUP / MENU',
  permission_codes VARCHAR(512) NULL COMMENT '逗号分隔，任一命中即可见；空表示登录可见',
  scope            VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT 'USER / ADMIN',
  sort_no          INT          NOT NULL DEFAULT 0,
  visible          TINYINT      NOT NULL DEFAULT 1,
  status           TINYINT      NOT NULL DEFAULT 1,
  deleted          TINYINT      NOT NULL DEFAULT 0,
  create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_sys_menu_key (menu_key),
  KEY idx_sys_menu_tree (scope, parent_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='数据库驱动动态菜单';

CREATE TABLE IF NOT EXISTS sys_dict_type (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  dict_type   VARCHAR(64)  NOT NULL,
  dict_name   VARCHAR(64)  NOT NULL,
  status      TINYINT      NOT NULL DEFAULT 1,
  remark      VARCHAR(255) NULL,
  deleted     TINYINT      NOT NULL DEFAULT 0,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_sys_dict_type (dict_type),
  KEY idx_sys_dict_type_status (status, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='通用数据字典类型';

CREATE TABLE IF NOT EXISTS sys_dict_item (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  dict_type   VARCHAR(64)  NOT NULL,
  dict_label  VARCHAR(64)  NOT NULL,
  dict_value  VARCHAR(128) NOT NULL,
  tag_type    VARCHAR(24)  NULL,
  sort_no     INT          NOT NULL DEFAULT 0,
  status      TINYINT      NOT NULL DEFAULT 1,
  remark      VARCHAR(255) NULL,
  deleted     TINYINT      NOT NULL DEFAULT 0,
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_sys_dict_item (dict_type, dict_value),
  KEY idx_sys_dict_item_query (dict_type, status, deleted, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='通用数据字典项';

INSERT IGNORE INTO sys_menu
  (id, parent_id, menu_key, title, path, component, icon, menu_type,
   permission_codes, scope, sort_no, visible, status)
VALUES
  (1,  NULL, 'user-today',           '今日',     '/today',                'today',             NULL, 'MENU',  'today:view',                            'USER', 10, 1, 1),
  (2,  NULL, 'user-qa',              '答疑',     '/learn/qa',             'learn-qa',          NULL, 'MENU',  '',                                      'USER', 20, 1, 1),
  (3,  NULL, 'user-docs',            '资料',     '/learn/docs',           'learn-docs',        NULL, 'MENU',  '',                                      'USER', 30, 1, 1),
  (4,  NULL, 'user-practice',        '练习',     NULL,                    NULL,                NULL, 'GROUP', '',                                      'USER', 40, 1, 1),
  (5,  4,    'user-practice-bank',   '刷题',     '/practice',             'practice',          NULL, 'MENU',  'question:view',                         'USER', 41, 1, 1),
  (6,  4,    'user-practice-wrong',  '错题本',   '/practice/wrong',       'wrong-book',        NULL, 'MENU',  '',                                      'USER', 42, 1, 1),
  (7,  4,    'user-practice-mock',   '模考',     '/practice/mock',        'mock-home',         NULL, 'MENU',  'mock:view',                             'USER', 43, 1, 1),
  (8,  4,    'user-practice-interview', '复试训练', '/practice/interview', 'interview-home',    NULL, 'MENU',  'interview:view',                        'USER', 44, 1, 1),
  (9,  NULL, 'user-report',          '报告',     NULL,                    NULL,                NULL, 'GROUP', '',                                      'USER', 50, 1, 1),
  (10, 9,    'user-report-overview', '报告概览', '/report',               'report',            NULL, 'MENU',  '',                                      'USER', 51, 1, 1),
  (11, 9,    'user-report-schools',  '择校对比', '/report/schools',       'school-list',       NULL, 'MENU',  'school:view',                           'USER', 52, 1, 1),
  (12, NULL, 'user-notices',         '资讯提醒', '/notices',              'notices',           NULL, 'MENU',  'notice:view',                           'USER', 60, 1, 1),
  (13, NULL, 'user-me',              '我',       '/me',                   'me',                NULL, 'MENU',  '',                                      'USER', 70, 1, 1),
  (14, NULL, 'user-admin-entry',     '管理后台', '/admin/dashboard',      'admin-entry',       NULL, 'MENU',  'admin:user:list,admin:role:list',       'USER', 80, 1, 1),
  (21, NULL, 'admin-dashboard',      '数据大屏', '/admin/dashboard',      'admin-dashboard',   NULL, 'MENU',  'admin:user:list',                       'ADMIN', 10, 1, 1),
  (22, NULL, 'admin-users',          '用户管理', '/admin/users',          'admin-users',       NULL, 'MENU',  'admin:user:list',                       'ADMIN', 20, 1, 1),
  (23, NULL, 'admin-roles',          '角色权限', '/admin/roles',          'admin-roles',       NULL, 'MENU',  'admin:role:list',                       'ADMIN', 30, 1, 1),
  (24, NULL, 'admin-permissions',    '权限字典', '/admin/permissions',    'admin-permissions', NULL, 'MENU',  'admin:role:list',                       'ADMIN', 40, 1, 1),
  (25, NULL, 'admin-logs',           '日志审计', '/admin/logs',           'admin-logs',        NULL, 'MENU',  'admin:user:list',                       'ADMIN', 50, 1, 1),
  (26, NULL, 'admin-knowledge',      '知识库',   '/admin/knowledge',      'admin-knowledge',   NULL, 'MENU',  'kb:view',                               'ADMIN', 60, 1, 1),
  (27, NULL, 'admin-notices',        '通知发布', '/admin/notices',        'admin-notices',     NULL, 'MENU',  'notice:publish',                        'ADMIN', 70, 1, 1),
  (28, NULL, 'admin-menus',          '菜单管理', '/admin/menus',          'admin-menus',       NULL, 'MENU',  'admin:role:list',                       'ADMIN', 80, 1, 1),
  (29, NULL, 'admin-dictionaries',   '数据字典', '/admin/dictionaries',   'admin-dictionaries',NULL, 'MENU',  'admin:role:list',                       'ADMIN', 90, 1, 1);

INSERT IGNORE INTO sys_dict_type
  (id, dict_type, dict_name, status, remark)
VALUES
  (1, 'common_status', '通用状态', 1, '启停状态公共字典'),
  (2, 'question_type', '题目类型', 1, '题库题型'),
  (3, 'difficulty',    '难度等级', 1, '题目难度');

INSERT IGNORE INTO sys_dict_item
  (id, dict_type, dict_label, dict_value, tag_type, sort_no, status)
VALUES
  (1,  'common_status', '启用', '1', 'success', 1, 1),
  (2,  'common_status', '停用', '0', 'danger',  2, 1),
  (11, 'question_type', '选择题', 'CHOICE',   'primary', 1, 1),
  (12, 'question_type', '填空题', 'BLANK',    'warning', 2, 1),
  (13, 'question_type', '解答题', 'SUBJECTIVE','success', 3, 1),
  (21, 'difficulty',    '简单',   'EASY',      'success', 1, 1),
  (22, 'difficulty',    '中等',   'MEDIUM',    'warning', 2, 1),
  (23, 'difficulty',    '困难',   'HARD',      'danger',  3, 1);
