-- ============================================================================
-- 数一知识库建设 · 成员 B · 迁移 V19
-- 内容：发布版本、处理版本与检索测试门禁
-- 目标：
--   1. 已发布文档重新解析时继续服务旧版本；
--   2. 新版本处理成功并通过检索测试后，才切换为对外版本；
--   3. 修改已发布切片后自动失效检索测试结果。
-- ============================================================================

ALTER TABLE kb_document_chunk
  ADD COLUMN content_version INT NOT NULL DEFAULT 1 COMMENT '切片所属处理版本';

ALTER TABLE kb_document_chunk
  ADD INDEX idx_chunk_doc_version (doc_id, content_version);

ALTER TABLE kb_document
  ADD COLUMN active_content_version INT NOT NULL DEFAULT 1 COMMENT '当前对外服务的切片版本，0 表示尚未发布',
  ADD COLUMN processing_content_version INT NOT NULL DEFAULT 1 COMMENT '最近一次处理生成的切片版本',
  ADD COLUMN retrieval_test_version INT NULL COMMENT '检索测试通过的切片版本',
  ADD COLUMN retrieval_test_time DATETIME NULL COMMENT '最近一次检索测试通过时间';

-- V18 已将历史 READY 文档回填为 PUBLISHED，对应切片默认版本为 1。
-- 非 READY 的历史文档没有可服务版本，避免把处理中/失败数据误标为已发布。
UPDATE kb_document
SET active_content_version = CASE
      WHEN publish_status = 'PUBLISHED' AND status = 'READY' THEN 1
      ELSE 0
    END,
    processing_content_version = 1,
    retrieval_test_version = NULL,
    retrieval_test_time = NULL;
