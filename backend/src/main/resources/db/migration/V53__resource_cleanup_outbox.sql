CREATE TABLE IF NOT EXISTS sys_resource_cleanup_task (
  id              BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_type       VARCHAR(40)  NOT NULL COMMENT 'VECTOR_DOC / VECTOR_KB / OBJECT_STORAGE',
  resource_key    VARCHAR(512) NOT NULL COMMENT '待删除文档 ID、知识库 ID 或对象 key',
  status          VARCHAR(24)  NOT NULL DEFAULT 'PENDING'
                  COMMENT 'PENDING / PROCESSING / RETRY_WAIT / DONE / FAILED',
  attempts        INT          NOT NULL DEFAULT 0,
  next_retry_at   DATETIME     NULL,
  last_error      VARCHAR(1000) NULL,
  finished_at     DATETIME     NULL,
  create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_resource_cleanup (task_type, resource_key),
  KEY idx_resource_cleanup_due (status, next_retry_at, update_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci
  COMMENT='跨数据库、向量库和对象存储的持久化清理 Outbox';
