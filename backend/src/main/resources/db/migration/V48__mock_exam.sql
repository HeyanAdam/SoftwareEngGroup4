-- ============================================================================
-- V48: 模考模块建表 + 演示 seed（所有者：丙）
-- 契约：《契约_今日页与三条业务线_V1.1》模考章节、《成员丙执行操作手册》§5
-- 号段说明：手册原定 V31，但 main 上迁移已推进到 V47（V31/V42 为空号），
--           Flyway 开启 validate-on-migrate 且未开 outOfOrder，
--           追加 V31 会使已迁移到 V47 的库启动报 resolved migration not applied，
--           故改用当前最大版本 + 1 的 V48。
-- 原则：
--   1) 只新建 mock_paper / mock_paper_question，不修改 question_attempt（属 V30）；
--   2) 不新建错题表，错题统一由 question_attempt.source = 'MOCK' 溯源；
--   3) seed 全部幂等，重复执行不产生第二份试卷；
--   4) 科目沿用题库真实取值，当前可组卷题目均为「专业课」。
-- ============================================================================

-- 1) 试卷主表
CREATE TABLE IF NOT EXISTS mock_paper (
  id                 BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id            BIGINT       NOT NULL COMMENT '试卷所有者',
  title              VARCHAR(128) NOT NULL COMMENT '试卷标题',
  subject            VARCHAR(32)  NOT NULL COMMENT '学科，取值同 question.subject',
  knowledge_point_id BIGINT       NULL     COMMENT '优先抽题的知识点，可为空',
  question_count     INT          NOT NULL COMMENT '题目数量',
  total_score        DECIMAL(6,2) NOT NULL DEFAULT 100.00 COMMENT '试卷满分',
  status             VARCHAR(20)  NOT NULL DEFAULT 'CREATED'
                     COMMENT 'CREATED/ANSWERING/SUBMITTED/SCORED，对外只暴露 SCORED',
  score              DECIMAL(6,2) NULL     COMMENT '得分，未交卷为空',
  correct_count      INT          NULL     COMMENT '答对题数，未交卷为空',
  started_at         DATETIME     NULL     COMMENT '开考时间',
  submitted_at       DATETIME     NULL     COMMENT '交卷时间',
  create_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_paper_user (user_id, status, create_time) COMMENT '列表页按用户与状态倒序',
  KEY idx_paper_kp (knowledge_point_id)
) COMMENT '模考试卷';

-- 2) 试卷题目明细
--    correct 保留三态：NULL 未判分、0 答错、1 答对
CREATE TABLE IF NOT EXISTS mock_paper_question (
  id          BIGINT PRIMARY KEY AUTO_INCREMENT,
  paper_id    BIGINT       NOT NULL COMMENT '所属试卷',
  question_id BIGINT       NOT NULL COMMENT '题目主键',
  seq         INT          NOT NULL COMMENT '卷内顺序，从 1 开始',
  score       DECIMAL(6,2) NOT NULL COMMENT '本题分值',
  user_answer VARCHAR(255) NULL     COMMENT '用户答案，多选以逗号分隔',
  correct     TINYINT      NULL     COMMENT '0=答错 1=答对 NULL=未判分',
  create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_paper_question (paper_id, question_id) COMMENT '同卷不重复出题',
  KEY idx_paper_seq (paper_id, seq)
) COMMENT '模考试卷题目明细';

-- 3) 演示 seed：student_demo 的一场已判分模考
--    题量固定 5、科目固定「专业课」，4 题答对 1 题答错，得分 80.00。
SET @uid = (SELECT id FROM sys_user WHERE username = 'student_demo');

INSERT INTO mock_paper
  (user_id, title, subject, knowledge_point_id, question_count, total_score,
   status, score, correct_count, started_at, submitted_at)
SELECT @uid, '专业课模拟卷（第 1 套）', '专业课', NULL, 5, 100.00,
       'SCORED', 80.00, 4,
       DATE_SUB(NOW(), INTERVAL 50 MINUTE), DATE_SUB(NOW(), INTERVAL 20 MINUTE)
FROM DUAL
WHERE @uid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM mock_paper
    WHERE user_id = @uid AND title = '专业课模拟卷（第 1 套）'
  );

SET @pid = (SELECT id FROM mock_paper
            WHERE user_id = @uid AND title = '专业课模拟卷（第 1 套）' LIMIT 1);

-- 4) 明细：按固定题号取 5 道题，顺序与对错写死，保证报告页展示稳定
INSERT IGNORE INTO mock_paper_question (paper_id, question_id, seq, score, user_answer, correct)
SELECT @pid, q.id, t.seq, 20.00,
       CASE WHEN t.correct = 1 THEN q.answer
            ELSE IF(q.answer = 'A', 'B', 'A') END,
       t.correct
FROM (
  SELECT 'Q_DS_BASIC_001'      AS code, 1 AS seq, 1 AS correct UNION ALL
  SELECT 'Q_DS_BASIC_002',              2,        1 UNION ALL
  SELECT 'Q_DS_STACKQUEUE_001',         3,        1 UNION ALL
  SELECT 'Q_DS_STACKQUEUE_002',         4,        1 UNION ALL
  SELECT 'Q_DS_STACKQUEUE_003',         5,        0
) t
JOIN question q ON q.question_code = t.code
WHERE @pid IS NOT NULL;