-- ============================================================================
-- V31: 学生模拟卷与模考作答（原计划由模考模块使用）
-- 仅为“试卷”增加一层聚合；错题继续写入 question_attempt，不新建第二套错题表。
-- ============================================================================

CREATE TABLE IF NOT EXISTS mock_paper (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  title VARCHAR(160) NOT NULL,
  subject VARCHAR(64) NOT NULL,
  knowledge_point_id BIGINT NULL,
  question_count INT NOT NULL,
  total_score DECIMAL(8,2) NOT NULL DEFAULT 100.00,
  score DECIMAL(8,2) NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/SCORED',
  submitted_at DATETIME NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_mock_paper_user_time (user_id, create_time),
  KEY idx_mock_paper_user_status (user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生模拟卷';

CREATE TABLE IF NOT EXISTS mock_paper_question (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  seq INT NOT NULL,
  score DECIMAL(8,2) NOT NULL DEFAULT 0.00,
  user_answer TEXT NULL,
  correct TINYINT NULL,
  answered_at DATETIME NULL,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_mock_paper_question (paper_id, question_id),
  UNIQUE KEY uk_mock_paper_seq (paper_id, seq),
  KEY idx_mock_paper_question_qid (question_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模拟卷题目与作答';
