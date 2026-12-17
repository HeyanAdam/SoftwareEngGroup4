-- V45: 目标院校回填的纯 SQL 兜底（评审意见 2）
-- 背景：V32 里的同一条 UPDATE 排在 V36 之前执行，而 student_demo 的目标记录由 V36 才插入，
--       空库 V1→V45 顺序执行时 V32 那条命中 0 行。这里在 V36 之后补一次，条件完全一致：
--       只更新已有记录、不新建第二条目标；已回填过的库再执行不产生任何变化（幂等）。
UPDATE user_study_goal g
JOIN sys_user u ON u.id = g.user_id AND u.username = 'student_demo'
JOIN school s ON s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
SET g.target_school_id = s.id,
    g.target_school_name = s.name,
    g.target_major = '计算机科学与技术',
    g.update_time = NOW()
WHERE g.target_school_id IS NULL
  AND g.deleted = 0;
