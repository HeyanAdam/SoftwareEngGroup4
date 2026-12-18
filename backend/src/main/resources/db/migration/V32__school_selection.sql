-- ============================================================================
-- V32: 择校三张表（所有者：成员丁）
-- 契约：《契约_今日页与三条业务线_V1.0》§6.3 择校接口、§7 建表 SQL
--       《团队执行契约》§6 迁移分配表：V32 择校、V33 日历资讯，均归丁
-- 原则：
--   1. 幂等：CREATE TABLE IF NOT EXISTS + INSERT IGNORE，空库/重复执行都安全；
--   2. 只增不改：不动 V1~V31，不抢 V34 及以后的版本号；
--   3. 数据必须有来源：national_line 为国家线（研招网），retest_line 只填
--      已核实到官方通知的两所学校，其余置 NULL，等人工按官方通知补，绝不编造；
--   4. 演示数据覆盖 30 所院校，每校 2 个专业（学硕 081200 + 专硕 085404），
--      每个专业 2023~2025 三年统计。
--   5. 不写死表级 COLLATE，跟随库默认；跨表中文字面量比较两侧都显式
--      COLLATE utf8mb4_general_ci，避免 Connector/J 的 0900 与库内 general 混排报 1267。
-- ============================================================================

CREATE TABLE IF NOT EXISTS school (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  name VARCHAR(128) NOT NULL,
  province VARCHAR(32) NOT NULL,
  city VARCHAR(32) NULL,
  level VARCHAR(32) NULL COMMENT '985/211/双一流/普通',
  school_type VARCHAR(32) NULL COMMENT '综合/理工/师范/财经',
  intro VARCHAR(2000) NULL,
  publish_status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_school_name (name, deleted),
  KEY idx_school_province (province, level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='院校';

CREATE TABLE IF NOT EXISTS school_major (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  school_id BIGINT NOT NULL,
  major_code VARCHAR(32) NULL,
  major_name VARCHAR(128) NOT NULL,
  degree_type VARCHAR(16) NOT NULL DEFAULT 'ACADEMIC' COMMENT 'ACADEMIC/PROFESSIONAL',
  college_name VARCHAR(128) NULL,
  exam_subjects VARCHAR(200) NULL COMMENT '101|201|301|408',
  deleted TINYINT NOT NULL DEFAULT 0,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  KEY idx_major_school (school_id),
  KEY idx_major_name (major_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='院校专业';

CREATE TABLE IF NOT EXISTS school_admission_stat (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  school_major_id BIGINT NOT NULL,
  year SMALLINT NOT NULL,
  planned_enrollment INT NULL,
  applicants INT NULL,
  admit_count INT NULL,
  retest_line INT NULL COMMENT '复试线（院线）',
  national_line INT NULL COMMENT '国家线',
  lowest_admitted_score INT NULL,
  avg_admitted_score INT NULL,
  source_url VARCHAR(512) NULL COMMENT '数据来源，答辩必问',
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  UNIQUE KEY uk_stat_major_year (school_major_id, year)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='院校专业历年招生';

-- ---------- 院校种子（30 所，覆盖 985 / 211 与 12 个省市） ----------
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('电子科技大学', '四川', '成都', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术为学校优势学科方向。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('四川大学', '四川', '成都', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院（软件学院、智能科学与技术学院）招收计算机科学与技术等专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('重庆大学', '重庆', '重庆', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院招收计算机科学与技术、软件工程等专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('西安电子科技大学', '陕西', '西安', '211', '理工', '教育部直属「双一流」建设高校，电子信息与计算机方向特色鲜明。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('北京邮电大学', '北京', '北京', '211', '理工', '教育部直属「双一流」建设高校，信息与通信工程、计算机方向特色鲜明。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('华中科技大学', '湖北', '武汉', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院办学历史较长。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('武汉大学', '湖北', '武汉', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院招收计算机科学与技术等专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('中南大学', '湖南', '长沙', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院位于长沙。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('湖南大学', '湖南', '长沙', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，信息科学与工程学院招收计算机类专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('东南大学', '江苏', '南京', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与工程学院位于南京。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('南京大学', '江苏', '南京', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学科办学历史悠久。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('浙江大学', '浙江', '杭州', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院位于杭州。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('上海交通大学', '上海', '上海', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，电子信息与电气工程学院招收计算机类专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('同济大学', '上海', '上海', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，电子与信息工程学院招收计算机类专业。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('北京航空航天大学', '北京', '北京', '985', '理工', '工业和信息化部直属全国重点大学，「双一流」建设高校，计算机学院位于北京。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('北京理工大学', '北京', '北京', '985', '理工', '工业和信息化部直属全国重点大学，「双一流」建设高校，计算机学院位于北京。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('哈尔滨工业大学', '黑龙江', '哈尔滨', '985', '理工', '工业和信息化部直属全国重点大学，「双一流」建设高校，计算学部位于哈尔滨。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('吉林大学', '吉林', '长春', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院位于长春。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('东北大学', '辽宁', '沈阳', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与工程学院位于沈阳。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('大连理工大学', '辽宁', '大连', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院位于大连。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('山东大学', '山东', '济南', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院位于济南与青岛。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('中国海洋大学', '山东', '青岛', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，信息科学与工程学部位于青岛。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('华南理工大学', '广东', '广州', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与工程学院位于广州。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('中山大学', '广东', '广州', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院位于广州。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('厦门大学', '福建', '厦门', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，信息学院位于厦门。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('兰州大学', '甘肃', '兰州', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，信息科学与工程学院位于兰州。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('西北工业大学', '陕西', '西安', '985', '理工', '工业和信息化部直属全国重点大学，「双一流」建设高校，计算机学院位于西安。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('西安交通大学', '陕西', '西安', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机科学与技术学院位于西安。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('天津大学', '天津', '天津', '985', '理工', '教育部直属全国重点大学，「双一流」建设高校，智能与计算学部位于天津。', 'PUBLISHED', 0, NOW(), NOW());
INSERT IGNORE INTO school (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES ('南开大学', '天津', '天津', '985', '综合', '教育部直属全国重点大学，「双一流」建设高校，计算机学院位于天津。', 'PUBLISHED', 0, NOW(), NOW());

-- ---------- 专业种子：学硕 081200 全量，专硕 085404 全量（便于同专业多校对比） ----------
INSERT IGNORE INTO school_major
  (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', '计算机学院', '101|201|301|408', 0, NOW(), NOW()
FROM school s
WHERE NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200');

INSERT IGNORE INTO school_major
  (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '085404', '计算机技术', 'PROFESSIONAL', '计算机学院', '101|201|301|408', 0, NOW(), NOW()
FROM school s
WHERE NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '085404');

-- ---------- 三年招生统计（2023~2025） ----------
-- 先给所有专业铺国家线（有来源），院线单独 UPDATE，避免一条语句里混多种口径。
INSERT IGNORE INTO school_admission_stat
  (school_major_id, year, planned_enrollment, applicants, admit_count, retest_line,
   national_line, lowest_admitted_score, avg_admitted_score, source_url, create_time, update_time)
SELECT m.id, 2023, NULL, NULL, NULL, NULL, 273, NULL, NULL, 'https://yz.chsi.com.cn/kyzx/kp/202502/20250224/2293352975.html', NOW(), NOW()
FROM school_major m
WHERE NOT EXISTS (SELECT 1 FROM school_admission_stat t
                  WHERE t.school_major_id = m.id AND t.year = 2023);
INSERT IGNORE INTO school_admission_stat
  (school_major_id, year, planned_enrollment, applicants, admit_count, retest_line,
   national_line, lowest_admitted_score, avg_admitted_score, source_url, create_time, update_time)
SELECT m.id, 2024, NULL, NULL, NULL, NULL, 273, NULL, NULL, 'https://yz.chsi.com.cn/kyzx/kp/202502/20250224/2293352975.html', NOW(), NOW()
FROM school_major m
WHERE NOT EXISTS (SELECT 1 FROM school_admission_stat t
                  WHERE t.school_major_id = m.id AND t.year = 2024);
INSERT IGNORE INTO school_admission_stat
  (school_major_id, year, planned_enrollment, applicants, admit_count, retest_line,
   national_line, lowest_admitted_score, avg_admitted_score, source_url, create_time, update_time)
SELECT m.id, 2025, NULL, NULL, NULL, NULL, 260, NULL, NULL, 'https://yz.chsi.com.cn/kyzx/kp/202502/20250224/2293352975.html', NOW(), NOW()
FROM school_major m
WHERE NOT EXISTS (SELECT 1 FROM school_admission_stat t
                  WHERE t.school_major_id = m.id AND t.year = 2025);

-- ---------- 已核实的院线单独回填（院线 + 来源 + 计划招生） ----------
-- 电子科技大学 081200：2023=340、2024=350、2025=335（学院复试通知 / 研招网）
-- 电子科技大学 085404：2023=345、2024=335、2025=320
-- 四川大学 081200：2023=319、2025=330（学院通知）、2024=310（第三方汇总，待官方复核）
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 340, t.source_url = 'https://yz.uestc.edu.cn/info/1082/4444.htm', t.planned_enrollment = NULL, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2023;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 350, t.source_url = 'https://www.scse.uestc.edu.cn/info/1015/15467.htm', t.planned_enrollment = 125, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2024;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 335, t.source_url = 'https://www.scse.uestc.edu.cn/info/1015/16911.htm', t.planned_enrollment = 108, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2025;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 345, t.source_url = 'https://yz.uestc.edu.cn/', t.planned_enrollment = NULL, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '085404' AND t.year = 2023;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 335, t.source_url = 'https://www.scse.uestc.edu.cn/info/1015/15467.htm', t.planned_enrollment = 145, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '085404' AND t.year = 2024;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 320, t.source_url = 'https://www.scse.uestc.edu.cn/info/1015/16911.htm', t.planned_enrollment = 140, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '085404' AND t.year = 2025;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 319, t.source_url = 'https://cs.scu.edu.cn/info/1247/17500.htm', t.planned_enrollment = NULL, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'四川大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2023;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 310, t.source_url = 'https://noobdream.com/schoolinfo/13/', t.planned_enrollment = NULL, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'四川大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2024;
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.retest_line = 330, t.source_url = 'https://cs.scu.edu.cn/info/1247/19011.htm', t.planned_enrollment = NULL, t.update_time = NOW()
WHERE s.name COLLATE utf8mb4_general_ci = _utf8mb4'四川大学' COLLATE utf8mb4_general_ci
  AND m.major_code = '081200' AND t.year = 2025;

-- ---------- 目标院校回填（只更新已有记录，不新建第二条目标） ----------
-- student_demo 的目标记录由 V36 创建，V32 先执行时可能还没有这条记录，
-- 应用启动时 SchoolDemoDataInitializer 会执行同样条件的幂等回填。
UPDATE user_study_goal g
JOIN sys_user u ON u.id = g.user_id AND u.username = 'student_demo'
JOIN school s ON s.name COLLATE utf8mb4_general_ci = _utf8mb4'电子科技大学' COLLATE utf8mb4_general_ci
SET g.target_school_id = s.id,
    g.target_school_name = s.name,
    g.target_major = '计算机科学与技术',
    g.update_time = NOW()
WHERE g.target_school_id IS NULL
  AND g.deleted = 0;
