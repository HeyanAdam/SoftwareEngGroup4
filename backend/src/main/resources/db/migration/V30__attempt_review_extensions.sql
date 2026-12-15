-- ============================================================================
-- V30: question_attempt 公共扩展（所有者：组长）
-- 契约：《契约_今日页与三条业务线_V1.0》§7「错题来源区分：不新建错题表，只加来源」
--       《团队执行契约》§6 迁移分配表：V30 由组长维护，必须先于 V31/V34 合并
-- 用途：乙的错题本 / 今日页待复习错题、丙的模考交卷回写，都读写这四列
-- 原则：只加列 + 补索引 + 回填旧数据，不改任何既有列，不动判分逻辑
-- ============================================================================

-- 1) 四个公共字段
--    source        来源区分，旧记录自动落 PRACTICE
--    source_ref_id 来源明细主键（当前用于 mock_paper.id，后续可放 conversation_id）
--    mastered      手动标记已掌握，错题本据此把题移出待复习列表
--    last_wrong_at 最近一次答错时间，错题本与今日页按它倒序
ALTER TABLE question_attempt
  ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'PRACTICE' COMMENT '来源：PRACTICE/MOCK/CHAT',
  ADD COLUMN source_ref_id BIGINT NULL COMMENT '来源明细主键，如 mock_paper.id',
  ADD COLUMN mastered TINYINT NOT NULL DEFAULT 0 COMMENT '手动标记已掌握：1=已掌握',
  ADD COLUMN last_wrong_at DATETIME NULL COMMENT '最近一次答错时间';

-- 2) 回填历史错题的 last_wrong_at
--    旧数据没有这一列，用提交时间兜底（没提交就用开始时间），保证错题本一上线就有排序依据。
--    只回填 correct = 0 的记录；答对的题 last_wrong_at 保持 NULL，表示从未答错。
UPDATE question_attempt
SET last_wrong_at = COALESCE(submitted_at, started_at)
WHERE correct = 0
  AND last_wrong_at IS NULL;

-- 3) 错题列表查询索引
--    乙的 GET /wrong-questions 与今日页 reviewQuestions 的固定条件：
--    WHERE user_id = ? AND correct = 0 AND mastered = 0，按 MAX(last_wrong_at) 倒序。
--    四列顺序按「等值条件 → 范围/排序」排列，可覆盖该查询的过滤与排序。
CREATE INDEX idx_attempt_user_wrong
  ON question_attempt (user_id, correct, mastered, last_wrong_at);
