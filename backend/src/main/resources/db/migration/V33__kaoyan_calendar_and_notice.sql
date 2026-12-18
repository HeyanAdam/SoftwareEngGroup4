-- ============================================================================
-- V33: 考研日历 + 政策/院校通知（所有者：成员丁）
-- 契约：《契约_今日页与三条业务线_V1.0》§6.3 资讯接口、§7 建表 SQL
--       《团队执行契约》§6 迁移分配表：V32 择校、V33 日历资讯，均归丁
-- 原则：
--   1. 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE，可重复执行；
--   2. 只增不改：不动 V1~V32，不抢别人的版本号；
--   3. 种子是「演示数据」，日期按往年规律给出并写明“以官方公告为准”，
--      不冒充官方原文；通知正文标注“演示数据”，答辩时不会被当成真实政策。
-- ============================================================================

-- ---------- 1) 考研日历 ----------
CREATE TABLE IF NOT EXISTS kaoyan_calendar (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  year SMALLINT NOT NULL,
  stage VARCHAR(32) NOT NULL COMMENT '大纲/预报名/正式报名/确认/准考证/初试/成绩/国家线/复试/调剂',
  title VARCHAR(128) NOT NULL,
  start_date DATE NULL,
  end_date DATE NULL,
  content VARCHAR(2000) NULL,
  notice_id BIGINT NULL,
  publish_status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  KEY idx_calendar_date (year, start_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='考研日历';

-- ---------- 2) 政策 / 院校通知 ----------
CREATE TABLE IF NOT EXISTS kaoyan_notice (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(200) NOT NULL,
  category VARCHAR(32) NOT NULL COMMENT 'POLICY/SCHOOL/EXAM',
  school_id BIGINT NULL,
  summary VARCHAR(500) NULL,
  content MEDIUMTEXT NULL,
  publish_status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED',
  publish_at DATETIME NULL,
  author_id BIGINT NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  KEY idx_notice_status (publish_status, publish_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='政策/院校通知';

-- ---------- 3) 日历种子：2027 考研（2026 年 12 月初试） ----------
-- 日期按「教育部往年节奏」推算，content 里统一写明“参考往年安排，以官方公告为准”，
-- 不编造“官方已公布”的事实；stage 取值与后端 CalendarStage 枚举一致。
INSERT IGNORE INTO kaoyan_calendar
  (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES
  (2027, '大纲', '2027 考研大纲发布（参考节点）', '2026-09-10', '2026-09-20',
   '参考往年安排：统考科目大纲一般在 9 月中旬发布，408 计算机学科专业基础大纲随教育部考试大纲同步。以官方公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '预报名', '应届生预报名（参考节点）', '2026-09-24', '2026-09-27',
   '参考往年安排：预报名面向应届本科毕业生，报名信息可在正式报名阶段修改。以研招网公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '正式报名', '全国硕士研究生招生考试正式报名（参考节点）', '2026-10-05', '2026-10-25',
   '参考往年安排：正式报名约 20 天，逾期不再补报；报名号与报考点一经确认不可随意更改。以研招网公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '确认', '网上确认 / 现场确认（参考节点）', '2026-11-01', '2026-11-05',
   '参考往年安排：网上确认需上传身份证、学历证明与手持照片，未通过确认报名无效。以报考点公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '准考证', '下载打印准考证（参考节点）', '2026-12-10', '2026-12-21',
   '参考往年安排：准考证在初试前约 10 天开放下载，正反面不得涂改。以研招网公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '初试', '2027 考研初试（参考节点）', '2026-12-19', '2026-12-20',
   '参考往年安排：初试一般为 12 月第三个周末，第一天上午思想政治理论、下午外国语，第二天上午业务课一、下午业务课二。以教育部公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '成绩', '初试成绩公布（参考节点）', '2027-02-20', '2027-02-28',
   '参考往年安排：成绩一般在 2 月下旬由各省教育考试院与招生单位公布，可申请复核。以官方公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '国家线', '国家线公布（参考节点）', '2027-03-10', '2027-03-20',
   '参考往年安排：国家线一般在 3 月中旬公布，34 所自划线院校更早。以教育部公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW()),
  (2027, '复试', '复试与调剂（参考节点）', '2027-03-20', '2027-04-30',
   '参考往年安排：复试由招生单位自主组织，调剂通过研招网调剂系统进行。以招生单位公告为准。',
   NULL, 'PUBLISHED', NOW(), NOW());

-- ---------- 4) 通知种子：2 条已发布 + 1 条草稿 ----------
-- 已发布的两条用于学生端列表 / 今日页 notices / 铃铛推送演示；
-- 草稿用于验证「未发布对学生不可见（404）」这条越权红线。
INSERT IGNORE INTO kaoyan_notice
  (title, category, school_id, summary, content, publish_status, publish_at, author_id,
   create_time, update_time)
SELECT '2027 考研报名时间参考安排（演示数据）', 'POLICY', NULL,
       '预报名 9 月下旬、正式报名 10 月上中旬，具体以研招网公告为准。',
       '这是一条演示用的政策通知，用于联调“后台发布 → 站内通知 → 今日页资讯”链路。\n\n正文要点：\n1. 预报名面向应届生，正式报名面向全部考生；\n2. 报名信息需在网报公告规定时间内完成网上确认；\n3. 本文不是官方原文，真实安排请以中国研究生招生信息网公告为准。',
       'PUBLISHED', DATE_SUB(NOW(), INTERVAL 2 DAY), (SELECT id FROM sys_user WHERE username = 'admin' LIMIT 1),
       NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM kaoyan_notice WHERE title = '2027 考研报名时间参考安排（演示数据）');

INSERT IGNORE INTO kaoyan_notice
  (title, category, school_id, summary, content, publish_status, publish_at, author_id,
   create_time, update_time)
SELECT '电子科技大学计算机学院复试科目参考（演示数据）', 'SCHOOL',
       (SELECT id FROM school
         WHERE name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
         LIMIT 1),
       '复试含专业笔试、外语测试与综合考核，具体以学院当年复试通知为准。',
       '这是一条演示用的院校通知，用于联调择校详情页与通知详情页的关联展示。\n\n参考信息：学院复试一般包含专业笔试（程序设计、数据结构、计算机组成原理、操作系统、计算机网络等）、外语测试与综合考核。\n\n本文为演示数据，正式要求以电子科技大学研究生招生网与学院当年复试通知为准。',
       'PUBLISHED', DATE_SUB(NOW(), INTERVAL 1 DAY), (SELECT id FROM sys_user WHERE username = 'admin' LIMIT 1),
       NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM kaoyan_notice WHERE title = '电子科技大学计算机学院复试科目参考（演示数据）');

INSERT IGNORE INTO kaoyan_notice
  (title, category, school_id, summary, content, publish_status, publish_at, author_id,
   create_time, update_time)
SELECT '草稿：复试材料清单（未发布，用于 404 验证）', 'EXAM', NULL,
       '草稿状态，学生端按契约应查不到。',
       '这条通知故意保持 DRAFT：学生端 GET /api/v1/notices/{id} 必须返回 404，后台列表可见。',
       'DRAFT', NULL, (SELECT id FROM sys_user WHERE username = 'admin' LIMIT 1),
       NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM kaoyan_notice WHERE title = '草稿：复试材料清单（未发布，用于 404 验证）');
