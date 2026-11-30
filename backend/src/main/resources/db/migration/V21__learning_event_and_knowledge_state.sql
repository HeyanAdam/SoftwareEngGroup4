-- ============================================================================
-- 实时推荐 · 成员 D · 迁移 V21
-- 内容：学习事件、用户知识点状态
-- 依据：《实时推荐_成员D_后端完整实现操作指南》第 6、7 章
-- ============================================================================

CREATE TABLE IF NOT EXISTS learning_event (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  event_type VARCHAR(40) NOT NULL,
  source_type VARCHAR(32) NOT NULL,
  source_id BIGINT NULL,
  message_id BIGINT NULL,
  knowledge_point_id BIGINT NULL,
  intent VARCHAR(40) NULL,
  confidence DECIMAL(5,4) NULL,
  value DECIMAL(8,4) NULL,
  idempotency_key VARCHAR(191) NOT NULL,
  occurred_at DATETIME NOT NULL,
  create_time DATETIME NOT NULL,
  UNIQUE KEY uk_learning_event_idem (idempotency_key),
  KEY idx_learning_event_user_kp_time (user_id, knowledge_point_id, occurred_at),
  KEY idx_learning_event_message (message_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学习事件';

CREATE TABLE IF NOT EXISTS user_knowledge_state (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  mastery_score DECIMAL(5,4) NOT NULL DEFAULT 0,
  short_term_confusion DECIMAL(5,4) NOT NULL DEFAULT 0,
  evidence_count INT NOT NULL DEFAULT 0,
  question_count_7d INT NOT NULL DEFAULT 0,
  wrong_count_7d INT NOT NULL DEFAULT 0,
  repeated_count_7d INT NOT NULL DEFAULT 0,
  last_event_at DATETIME NULL,
  last_recommended_at DATETIME NULL,
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_user_kp_state (user_id, knowledge_point_id),
  KEY idx_kp_state_weak (user_id, mastery_score, last_event_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户知识点状态';
