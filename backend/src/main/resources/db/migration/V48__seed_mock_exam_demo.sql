-- ============================================================================
-- V48: 统一演示账号的一场已判分模考
-- 依赖 V36 已创建 student_demo、V23 已提供 5 道 Q_DS_* 已发布题。
-- 可重复执行；错题继续进入 question_attempt，不产生额外错题表数据。
-- ============================================================================

SET @mock_uid = (SELECT id FROM sys_user WHERE username = 'student_demo' LIMIT 1);

INSERT INTO mock_paper
  (user_id, title, subject, knowledge_point_id, question_count, total_score, score,
   status, submitted_at, create_time, update_time)
SELECT @mock_uid, '专业课模拟卷 · 演示', '专业课', NULL, 5, 100.00, 80.00,
       'SCORED', DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)
WHERE @mock_uid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM mock_paper
    WHERE user_id = @mock_uid AND title = '专业课模拟卷 · 演示'
  );

SET @mock_paper = (
  SELECT id FROM mock_paper
  WHERE user_id = @mock_uid AND title = '专业课模拟卷 · 演示'
  ORDER BY id ASC LIMIT 1
);

INSERT INTO mock_paper_question
  (paper_id, question_id, seq, score, user_answer, correct, answered_at, create_time, update_time)
SELECT @mock_paper, q.id, seed.seq, 20.00, seed.user_answer, seed.correct,
       DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY)
FROM question q
JOIN (
  SELECT 'Q_DS_BASIC_001' AS code, 1 AS seq, 'A' AS user_answer, 1 AS correct
  UNION ALL SELECT 'Q_DS_BASIC_002', 2, 'B', 1
  UNION ALL SELECT 'Q_DS_STACKQUEUE_001', 3, 'B', 1
  UNION ALL SELECT 'Q_DS_STACKQUEUE_002', 4, 'A', 1
  UNION ALL SELECT 'Q_DS_STACKQUEUE_003', 5, 'B', 0
) seed ON seed.code = q.question_code
WHERE @mock_paper IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM mock_paper_question exist
    WHERE exist.paper_id = @mock_paper AND exist.question_id = q.id
  );

INSERT INTO question_attempt
  (user_id, question_id, recommendation_id, task_id, answer, correct, status,
   started_at, submitted_at, duration_seconds, source, source_ref_id, mastered, last_wrong_at)
SELECT @mock_uid, q.id, NULL, NULL, 'B', 0, 'SUBMITTED',
       DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY), 0,
       'MOCK', @mock_paper, 0, DATE_SUB(NOW(), INTERVAL 1 DAY)
FROM question q
WHERE @mock_paper IS NOT NULL
  AND q.question_code = 'Q_DS_STACKQUEUE_003'
  AND NOT EXISTS (
    SELECT 1 FROM question_attempt exist
    WHERE exist.user_id = @mock_uid AND exist.source = 'MOCK'
      AND exist.source_ref_id = @mock_paper AND exist.question_id = q.id
  );
