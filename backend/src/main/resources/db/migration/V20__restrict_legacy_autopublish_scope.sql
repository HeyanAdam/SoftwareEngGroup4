-- ============================================================================
-- 数一知识库建设 · 迁移 V20 · 收紧 V18 的存量自动发布范围
-- 背景：V18 把「所有 status='READY' 的文档」和「所有 status=1 的知识库」无条件置为
--       PUBLISHED。而学生答疑的检索范围是「visibility=PUBLIC + status=1 +
--       publish_status=PUBLISHED」的所有库，建库接口默认 visibility=PUBLIC，
--       结果是历史遗留的测试/个人资料文档一上线就进入全体学生的答疑引用。
--
-- 口径：只让「数学一」这一批内容自动发布；判定条件与 V18 补科目口径保持一致：
--       kb.subject = '数学一' 或 kb.name LIKE '%数学一%'。
--       其余库的文档退回 DRAFT，库本身也退回 DRAFT（恢复 V18 之前的状态，
--       确实需要开放的库由管理员在后台手动发布）。
--
-- 说明：本迁移与 V18 叠加执行，新库先跑 V18 再跑 V20，最终状态一致；
--       已经跑过 V18 的环境只执行本迁移即可修正。
--       项目目前只有「数学一」一个科目，后续新增科目时必须同步调整本条件。
-- ============================================================================

-- ---------- 1. 非数学一库的已发布文档退回草稿 ----------
UPDATE kb_document d
JOIN kb_knowledge_base kb ON d.kb_id = kb.id
SET d.publish_status = 'DRAFT'
WHERE d.publish_status = 'PUBLISHED'
  AND (kb.subject IS NULL OR kb.subject <> '数学一')
  AND kb.name NOT LIKE '%数学一%';

-- ---------- 2. 非数学一的知识库退回草稿（恢复 V18 前状态，防止整库暴露） ----------
UPDATE kb_knowledge_base kb
SET kb.publish_status = 'DRAFT'
WHERE kb.publish_status = 'PUBLISHED'
  AND (kb.subject IS NULL OR kb.subject <> '数学一')
  AND kb.name NOT LIKE '%数学一%';

-- ---------- 3. 数学一库兜底：确保科目字段可用于后续检索过滤 ----------
UPDATE kb_knowledge_base kb
SET kb.subject = '数学一'
WHERE (kb.subject IS NULL OR kb.subject = '')
  AND kb.name LIKE '%数学一%';
