-- ============================================================================
-- 数一知识库建设 · 成员 B · 迁移 V18
-- 内容：V16 引入 publish_status / subject 后的存量数据回填
-- 背景：ALTER TABLE ... NOT NULL DEFAULT 'DRAFT' 会把**所有历史行**填成 DRAFT，
--       而学生答疑链路要求 READY + PUBLISHED，迁移一跑老文档全部退出检索。
--       同理，V16 新增的 subject 对老数据是 NULL，科目识别上线后按 subject 过滤会漏掉老切片。
-- 要求：本迁移与 V16、V17 一起交付；执行顺序必须是 V16 → V17 → V18。
-- ============================================================================

-- ---------- 1. 存量已就绪文档回填为已发布 ----------
-- 只动 READY 的文档：FAILED / PARSING 的仍然是草稿，等运营处理完再发布
UPDATE kb_document
SET publish_status = 'PUBLISHED'
WHERE status = 'READY'
  AND publish_status = 'DRAFT';

-- ---------- 2. 存量知识库回填为已发布 ----------
UPDATE kb_knowledge_base
SET publish_status = 'PUBLISHED'
WHERE status = 1
  AND publish_status = 'DRAFT';

-- ---------- 3. 存量文档补科目 ----------
-- 优先继承知识库科目，知识库没配则按项目当前唯一科目「数学一」兜底，
-- 与 DocumentProcessService#resolveSubject 的口径保持一致。
UPDATE kb_document d
JOIN kb_knowledge_base kb ON d.kb_id = kb.id
SET d.subject = COALESCE(kb.subject, '数学一')
WHERE d.subject IS NULL OR d.subject = '';

-- ---------- 4. 存量知识库补科目（仅限名字明确是数学一的库） ----------
-- 不做全表猜测：只回填名字里带“数学一”的库，其余留给运营在后台补。
UPDATE kb_knowledge_base
SET subject = '数学一'
WHERE (subject IS NULL OR subject = '')
  AND name LIKE '%数学一%';
