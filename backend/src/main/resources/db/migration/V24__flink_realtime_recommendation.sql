-- ============================================================================
-- 实时推荐 · Flink 闭环
-- 事件流、Kafka Outbox、Redis/MySQL 画像投影
-- ============================================================================

ALTER TABLE learning_event
  ADD COLUMN session_id VARCHAR(80) NULL AFTER source_id,
  ADD COLUMN resource_type VARCHAR(32) NULL AFTER message_id,
  ADD COLUMN resource_id BIGINT NULL AFTER resource_type,
  ADD COLUMN metadata_json JSON NULL AFTER value;

CREATE TABLE IF NOT EXISTS stream_event_outbox (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  event_id VARCHAR(80) NOT NULL,
  topic VARCHAR(128) NOT NULL,
  partition_key VARCHAR(80) NOT NULL,
  message_type VARCHAR(40) NOT NULL,
  payload_json JSON NOT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  retry_count INT NOT NULL DEFAULT 0,
  next_retry_at DATETIME NULL,
  last_error VARCHAR(1000) NULL,
  published_at DATETIME NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_stream_outbox_event (event_id),
  KEY idx_stream_outbox_due (status, next_retry_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Kafka学习事件Outbox';

CREATE TABLE IF NOT EXISTS realtime_user_profile (
  user_id BIGINT NOT NULL,
  subject_code VARCHAR(32) NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  mastery_score DECIMAL(5,4) NOT NULL DEFAULT 0,
  confusion_score DECIMAL(5,4) NOT NULL DEFAULT 0,
  question_count_5m INT NOT NULL DEFAULT 0,
  wrong_count_30m INT NOT NULL DEFAULT 0,
  correct_rate_7d DECIMAL(5,4) NOT NULL DEFAULT 0,
  recommendation_click_rate DECIMAL(5,4) NOT NULL DEFAULT 0,
  last_active_at DATETIME NOT NULL,
  profile_version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  PRIMARY KEY (user_id, subject_code, knowledge_point_id),
  KEY idx_realtime_profile_active (user_id, last_active_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Flink实时用户画像投影';
