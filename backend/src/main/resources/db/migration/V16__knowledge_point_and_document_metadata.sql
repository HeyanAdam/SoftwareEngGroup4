-- ============================================================================
-- 数一知识库建设 · 成员 B · 迁移 V16
-- 内容：知识点模型 + 知识库/文档/切片元数据扩展 + 文档-知识点关系
-- 依据：《知识库建设_00_共同契约与集成分支流程》第 6、7 章
-- 注意：MySQL 8.0 的 ALTER TABLE 不支持 ADD COLUMN IF NOT EXISTS，
--      由 Flyway 的版本号保证只执行一次，这里不加 IF NOT EXISTS。
-- ============================================================================

-- ---------- 1. 知识点 ----------
CREATE TABLE IF NOT EXISTS knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(64) NOT NULL COMMENT '稳定ID，格式 KP_MATH1_<MODULE>_<3位>',
  subject VARCHAR(32) NOT NULL COMMENT '科目，例如 数学一',
  parent_id BIGINT NULL COMMENT '父知识点',
  name VARCHAR(128) NOT NULL,
  description VARCHAR(1000) NULL,
  exam_requirement VARCHAR(1000) NULL COMMENT '考纲要求',
  difficulty VARCHAR(16) NULL COMMENT 'EASY/MEDIUM/HARD',
  sort INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  version INT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_kp_code (code),
  KEY idx_kp_subject_parent (subject, parent_id, status)
) COMMENT '知识点';

CREATE TABLE IF NOT EXISTS knowledge_point_alias (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  knowledge_point_id BIGINT NOT NULL,
  alias VARCHAR(128) NOT NULL,
  UNIQUE KEY uk_kp_alias (knowledge_point_id, alias),
  KEY idx_kp_alias_text (alias)
) COMMENT '知识点别名';

-- ---------- 2. 知识库扩展 ----------
ALTER TABLE kb_knowledge_base
  ADD COLUMN subject VARCHAR(32) NULL COMMENT '科目',
  ADD COLUMN publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/ARCHIVED';

-- ---------- 3. 文档扩展 ----------
ALTER TABLE kb_document
  ADD COLUMN subject VARCHAR(32) NULL COMMENT '科目',
  ADD COLUMN doc_type VARCHAR(32) NULL COMMENT 'SYLLABUS/TEXTBOOK/LECTURE/KNOWLEDGE_CARD/PAST_EXAM/OTHER',
  ADD COLUMN source_name VARCHAR(255) NULL COMMENT '来源名称',
  ADD COLUMN source_url VARCHAR(1000) NULL COMMENT '来源链接',
  ADD COLUMN authority VARCHAR(32) NULL COMMENT 'OFFICIAL/UNIVERSITY/TEAM_REVIEWED/PERSONAL',
  ADD COLUMN exam_year INT NULL COMMENT '真题年份',
  ADD COLUMN publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/ARCHIVED';

-- ---------- 4. 切片扩展 ----------
ALTER TABLE kb_document_chunk
  ADD COLUMN knowledge_point_id BIGINT NULL COMMENT '主知识点，一个切片只能有一个',
  ADD COLUMN page_no INT NULL,
  ADD COLUMN chapter VARCHAR(255) NULL,
  ADD COLUMN heading VARCHAR(255) NULL,
  ADD COLUMN content_type VARCHAR(32) NULL COMMENT 'DEFINITION/THEOREM/EXAMPLE/EXERCISE/OTHER';

-- ---------- 5. 文档与知识点关系 ----------
CREATE TABLE IF NOT EXISTS kb_document_knowledge_point (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  document_id BIGINT NOT NULL,
  knowledge_point_id BIGINT NOT NULL,
  relation_type VARCHAR(20) NOT NULL DEFAULT 'PRIMARY' COMMENT 'PRIMARY/PREREQUISITE/RELATED',
  weight DECIMAL(5,4) NOT NULL DEFAULT 1,
  UNIQUE KEY uk_doc_kp (document_id, knowledge_point_id),
  KEY idx_kp_doc (knowledge_point_id, document_id)
) COMMENT '文档-知识点关系';

-- ---------- 6. 索引 ----------
CREATE INDEX idx_doc_publish ON kb_document (publish_status, subject);
CREATE INDEX idx_chunk_kp ON kb_document_chunk (knowledge_point_id);
CREATE INDEX idx_doc_kb_status ON kb_document (kb_id, status);
