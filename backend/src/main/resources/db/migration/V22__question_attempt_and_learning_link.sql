-- ============================================================================
-- 实时推荐 · 成员 D · 迁移 V22
-- 内容：题目尝试表；推荐/学习任务补充知识点、题目、来源、建议截止时间；
--       STUDENT 绑定 question:view
-- ============================================================================

CREATE TABLE IF NOT EXISTS question_attempt (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  recommendation_id BIGINT NULL,
  task_id BIGINT NULL,
  answer TEXT NULL,
  correct TINYINT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'STARTED',
  started_at DATETIME NOT NULL,
  submitted_at DATETIME NULL,
  duration_seconds INT NULL,
  UNIQUE KEY uk_attempt_user_recommendation (user_id, recommendation_id),
  KEY idx_attempt_user_time (user_id, started_at),
  KEY idx_attempt_user_question (user_id, question_id, started_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='题目尝试';

ALTER TABLE user_recommendation
  ADD COLUMN knowledge_point_id BIGINT NULL,
  ADD COLUMN question_id BIGINT NULL,
  ADD COLUMN reason_code VARCHAR(64) NULL,
  ADD COLUMN difficulty VARCHAR(16) NULL,
  ADD COLUMN suggested_due_at DATETIME NULL,
  ADD COLUMN reason_tags_json JSON NULL;

ALTER TABLE study_task
  ADD COLUMN knowledge_point_id BIGINT NULL,
  ADD COLUMN question_id BIGINT NULL,
  ADD COLUMN source_type VARCHAR(32) NULL,
  ADD COLUMN source_id BIGINT NULL;

-- STUDENT 绑定 question:view（幂等）
INSERT IGNORE INTO sys_permission (perm_code, perm_name, perm_type, parent_id, path, sort)
VALUES ('question:view', '浏览题库', 'API', 0, NULL, 49);

INSERT IGNORE INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_code = 'question:view'
WHERE r.role_code = 'STUDENT';
