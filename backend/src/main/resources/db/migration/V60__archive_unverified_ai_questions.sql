-- V60：下线早期 AI 动态出题产生的未核验题目。
-- 这些题目曾以 kp.subject 落库，但模型可能生成其他学科内容，随后又被自动关联到原知识点；
-- 继续处于 PUBLISHED 会污染普通刷题、错题重做和实时推荐。正式题库使用人工维护的
-- Q_MATH1 / Q_408 / Q_DS 题号族，这里保留数据但归档，便于管理后台后续人工复核。
UPDATE question
SET publish_status = 'ARCHIVED',
    update_time = NOW()
WHERE question_code LIKE 'Q_AI_%'
  AND publish_status = 'PUBLISHED';

-- 已生成的实时推荐卡同样要失效，否则页面仍会按旧推荐 ID 展示被归档的污染题。
UPDATE user_recommendation r
JOIN question q ON q.id = r.question_id
SET r.status = 'EXPIRED',
    r.update_time = NOW()
WHERE q.question_code LIKE 'Q_AI_%'
  AND r.scene = 'REALTIME_PROFILE'
  AND r.status = 'ACTIVE';
