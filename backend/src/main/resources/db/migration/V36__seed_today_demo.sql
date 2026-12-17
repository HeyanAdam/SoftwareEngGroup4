-- ============================================================================
-- V36: 统一测试账号 + 今日页演示数据（所有者：组长）
-- 契约：《组长_执行操作手册》4.8「准备统一测试账号和 seed」
--       《契约_今日页与三条业务线_V1.0》§5.5「weakKnowledgePoints 至少 3 条」
-- 原则：
--   1. 全部幂等：INSERT IGNORE / NOT EXISTS 守卫，重复执行不产生重复数据；
--   2. 不依赖任何人的功能分支：只用 V1~V35 已存在的表和 V23 已种的知识点/题目；
--   3. 该账号是「演示 + 联调」账号，不是管理员：只绑 STUDENT 角色；
--   4. 空数据库启动后执行完迁移即可登录，不需要手工点页面造数据。
--
-- 账号：student_demo / student123（BCrypt 入库，明文只写在本注释和交付文档里）
--
-- 本迁移覆盖 4.8 的前 7 项；后 3 项（模考、院校对比、复试报告）依赖
-- V31/V32/V34 的表，由丙/丁/戊在各自迁移里补，见交付文档第 5 节的交接清单。
-- ============================================================================

-- 0) 演示账号
INSERT IGNORE INTO sys_user (username, password_hash, nickname, email, status)
VALUES ('student_demo',
        '$2a$10$gSyZrYk0cheWoJAL5CtD9.gZtDjNDu6g7zc/3NLOvD6uhjW5flAGm',
        '演示学生', 'student_demo@example.com', 1);

-- 只绑 STUDENT：没有 admin:* 权限，D7 才能用它验证「学生调管理接口 403」
INSERT IGNORE INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON r.role_code = 'STUDENT'
WHERE u.username = 'student_demo';

SET @uid = (SELECT id FROM sys_user WHERE username = 'student_demo');
SET @today = CURDATE();

-- 1) 备考目标：目标院校 + 考试日期（今日页倒计时来源）
--    exam_date 刻意设为 2027-12-25：契约 §5.2 示例就是这一天，前端可对照验收。
INSERT IGNORE INTO user_study_goal
  (user_id, target_school_name, target_major, exam_year, exam_date, plan_type, status, deleted, version, create_time, update_time)
VALUES
  (@uid, '电子科技大学', '计算机科学与技术', 2028, '2027-12-25', 1, 1, 0, 0, NOW(), NOW());

-- 2) 第三个薄弱知识点：级数的敛散性（V23 只有两个数据结构知识点，凑够 3 条）
INSERT IGNORE INTO knowledge_point
  (code, subject, name, description, exam_requirement, difficulty, sort, status)
VALUES
  ('KP_MATH1_SERIES_001', '数学一', '级数的敛散性',
   '正项级数判别法、交错级数与莱布尼茨判别法、绝对收敛与条件收敛。',
   '掌握常数项级数敛散性判别', 'MEDIUM', 20, 1);

INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '级数' FROM knowledge_point WHERE code = 'KP_MATH1_SERIES_001';
INSERT IGNORE INTO knowledge_point_alias (knowledge_point_id, alias)
SELECT id, '条件收敛' FROM knowledge_point WHERE code = 'KP_MATH1_SERIES_001';

-- 3) 三个薄弱知识点状态（今日页 weakKnowledgePoints，契约要求 ≥ 3 条）
INSERT IGNORE INTO user_knowledge_state
  (user_id, knowledge_point_id, mastery_score, short_term_confusion, evidence_count,
   question_count_7d, wrong_count_7d, repeated_count_7d, last_event_at, version, create_time, update_time)
SELECT @uid, k.id, s.mastery, s.confusion, s.evidence, s.q7d, s.wrong7d, s.repeat7d,
       DATE_SUB(NOW(), INTERVAL (s.hours_ago) HOUR), 0, NOW(), NOW()
FROM knowledge_point k
JOIN (
  SELECT 'KP_MATH1_SERIES_001' AS code, 0.3200 AS mastery, 0.4800 AS confusion, 6 AS evidence,
         7 AS q7d, 5 AS wrong7d, 3 AS repeat7d, 3 AS hours_ago
  UNION ALL SELECT 'KP_DS_BASIC_001',      0.4500, 0.3000, 4, 4, 2, 1, 26
  UNION ALL SELECT 'KP_DS_STACKQUEUE_001', 0.2800, 0.5200, 8, 6, 4, 2, 6
) s ON s.code = k.code;

-- 4) 今日计划
INSERT IGNORE INTO study_plan (user_id, plan_date, title, status, version, create_time, update_time)
VALUES (@uid, @today, '今日学习', 'ACTIVE', 0, NOW(), NOW());

SET @plan = (SELECT id FROM study_plan WHERE user_id = @uid AND plan_date = @today LIMIT 1);

-- 5) 今日 4 个任务：1 个已完成 + 3 个待办，正好对上契约示例的 1/4
--    任务只带 ID（knowledge_point_id / question_id），名称字段仅作展示冗余（契约 §1.1）
INSERT INTO study_task
  (plan_id, user_id, plan_date, title, subject, knowledge_point, estimated_minutes, due_at,
   status, priority, version, completed_at, deleted, create_time, update_time,
   knowledge_point_id, question_id, source_type, source_id)
SELECT @plan, @uid, @today, t.title, t.subject, t.kp_name, t.minutes,
       TIMESTAMP(@today, '21:00:00'), t.status, t.priority, 0, t.completed_at, 0, NOW(), NOW(),
       k.id, q.id, t.source_type, NULL
FROM (
  SELECT '级数的敛散性专项'    AS title, '数学一' AS subject, '级数的敛散性' AS kp_name, 30 AS minutes,
         'TODO' AS status, 80 AS priority, CAST(NULL AS DATETIME) AS completed_at,
         'RECOMMENDATION' AS source_type, 'KP_MATH1_SERIES_001' AS kp_code, CAST(NULL AS CHAR(64)) AS q_code
  UNION ALL
  SELECT '数据结构基础复盘', '专业课', '数据结构基础', 25, 'COMPLETED', 60, DATE_SUB(NOW(), INTERVAL 2 HOUR),
         'PLAN', 'KP_DS_BASIC_001', NULL
  UNION ALL
  SELECT '栈与队列专项练习', '专业课', '栈与队列', 15, 'TODO', 70, NULL,
         'PLAN', 'KP_DS_STACKQUEUE_001', 'Q_DS_STACKQUEUE_003'
  UNION ALL
  SELECT '错题重做：栈和队列', '专业课', '栈与队列', 10, 'TODO', 55, NULL,
         'WRONG_BOOK', 'KP_DS_STACKQUEUE_001', 'Q_DS_STACKQUEUE_001'
) t
JOIN knowledge_point k ON k.code = t.kp_code
LEFT JOIN question q ON q.question_code = t.q_code
WHERE NOT EXISTS (
  SELECT 1 FROM study_task exist
  WHERE exist.user_id = @uid AND exist.plan_date = @today AND exist.title = t.title
);

-- 6) 2 道未掌握错题（今日页 reviewQuestions，契约要求 2 条）
--    直接写 question_attempt：错题 = correct=0 去重，不新建错题表（契约 §6.1）
INSERT INTO question_attempt
  (user_id, question_id, recommendation_id, task_id, answer, correct, status,
   started_at, submitted_at, duration_seconds, source, source_ref_id, mastered, last_wrong_at)
SELECT @uid, q.id, NULL, NULL, 'A', 0, 'SUBMITTED',
       DATE_SUB(NOW(), INTERVAL (w.hours_ago + 1) HOUR), DATE_SUB(NOW(), INTERVAL (w.hours_ago) HOUR),
       60, 'PRACTICE', NULL, 0, DATE_SUB(NOW(), INTERVAL (w.hours_ago) HOUR)
FROM question q
JOIN (
  SELECT 'Q_DS_STACKQUEUE_001' AS q_code, 6 AS hours_ago
  UNION ALL SELECT 'Q_DS_STACKQUEUE_002', 30
) w ON w.q_code = q.question_code
WHERE NOT EXISTS (
  SELECT 1 FROM question_attempt exist
  WHERE exist.user_id = @uid AND exist.question_id = q.id AND exist.correct = 0
);

-- 7) 1 条 ACTIVE 推荐（今日页 recommendations）
--    dedup_key 固定，重复执行由唯一键挡掉；action_path 只是旧的展示字段，跳转以 deepLink 为准
INSERT IGNORE INTO user_recommendation
  (user_id, scene, context_type, context_id, type, title, reason, action_type, action_label,
   action_path, score, estimated_minutes, subject, knowledge_point, status,
   accepted_task_id, dedup_key, expires_at, create_time, update_time,
   knowledge_point_id, question_id, reason_code, difficulty, suggested_due_at, reason_tags_json)
SELECT @uid, 'TODAY', 'KNOWLEDGE_POINT', k.id, 'QUESTION',
       '同类题强化：栈和队列', '你最近两次都在栈与队列上判错，换个问法再练一遍',
       'PRACTICE', '去做这道题', CONCAT('/practice/question/', q.id),
       0.8600, 8, '专业课', '栈与队列', 'ACTIVE',
       NULL, 'seed:today:demo:recommendation:1', DATE_ADD(NOW(), INTERVAL 3 DAY), NOW(), NOW(),
       k.id, q.id, 'REPEATED_WRONG', 'MEDIUM', DATE_ADD(NOW(), INTERVAL 1 DAY),
       JSON_ARRAY('连续错2次', '同一知识点')
FROM knowledge_point k
JOIN question q ON q.question_code = 'Q_DS_STACKQUEUE_003'
WHERE k.code = 'KP_DS_STACKQUEUE_001';

-- 8) 1 条未读通知（今日页 badges.unreadNotifications + notices）
INSERT IGNORE INTO user_notification
  (user_id, type, severity, title, content, action_path, is_read, read_at, dedup_key, create_time, update_time)
VALUES
  (@uid, 'CALENDAR', 'INFO', '预报名开始',
   '2028 届考研预报名 2027-09-24 开始，身份证、学历证明、照片提前准备好。',
   '/me', 0, NULL, 'seed:today:demo:notification:1', NOW(), NOW());

-- 9) 1 条最近答疑（今日页 recentChat）
INSERT INTO chat_conversation (user_id, title, kb_id, deleted, create_time, update_time)
SELECT @uid, '级数为什么是条件收敛', NULL, 0, DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 20 HOUR)
FROM DUAL
WHERE NOT EXISTS (
  SELECT 1 FROM chat_conversation exist
  WHERE exist.user_id = @uid AND exist.title = '级数为什么是条件收敛' AND exist.deleted = 0
);

SET @conv = (SELECT id FROM chat_conversation
             WHERE user_id = @uid AND title = '级数为什么是条件收敛' AND deleted = 0
             ORDER BY id LIMIT 1);

INSERT INTO chat_message
  (conversation_id, user_id, role, content, references_json, model_name, prompt_tokens, completion_tokens, create_time)
SELECT @conv, @uid, 'user', '那这个级数为什么是条件收敛……', NULL, NULL, 0, 0,
       DATE_SUB(NOW(), INTERVAL 20 HOUR)
FROM DUAL
WHERE @conv IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM chat_message exist
    WHERE exist.conversation_id = @conv AND exist.role = 'user'
  );
