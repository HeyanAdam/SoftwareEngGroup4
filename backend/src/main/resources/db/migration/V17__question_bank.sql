-- ============================================================================
-- 数一知识库建设 · 成员 B · 迁移 V14
-- 内容：题库（question / question_knowledge_point）
-- 依据：《知识库建设_00_共同契约与集成分支流程》第 8 章
-- ============================================================================

CREATE TABLE IF NOT EXISTS question (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_code VARCHAR(64) NOT NULL COMMENT '题号，例如 Q_MATH1_CALC_007_001',
  subject VARCHAR(32) NOT NULL,
  type VARCHAR(32) NOT NULL COMMENT 'SINGLE_CHOICE/MULTIPLE_CHOICE/TRUE_FALSE/SHORT_ANSWER/CALCULATION/PROOF',
  difficulty VARCHAR(16) NOT NULL COMMENT 'EASY/MEDIUM/HARD',
  stem TEXT NOT NULL,
  options_json JSON NULL COMMENT '选择题选项，非选择题为 NULL',
  answer TEXT NOT NULL,
  explanation TEXT NOT NULL,
  source_name VARCHAR(255) NULL,
  review_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PENDING_REVIEW/APPROVED/REJECTED',
  publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/ARCHIVED',
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_question_code (question_code),
  KEY idx_question_subject_status (subject, review_status, publish_status)
) COMMENT '题目';

CREATE TABLE IF NOT EXISTS question_knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  question_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  relation_type VARCHAR(20) NOT NULL DEFAULT 'PRIMARY' COMMENT 'PRIMARY/PREREQUISITE/RELATED',
  weight DECIMAL(5,4) NOT NULL DEFAULT 1,
  UNIQUE KEY uk_question_kp (question_id, knowledge_point_id),
  KEY idx_question_kp_kp (knowledge_point_id, question_id)
) COMMENT '题目-知识点关系';
