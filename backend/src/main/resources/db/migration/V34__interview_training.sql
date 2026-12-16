-- ============================================================================
-- V34: 复试训练模块（所有者：戊）
-- 契约：《契约_复试训练》§7 表结构冻结字段
-- 原则：
--   1. 全部幂等：INSERT IGNORE / NOT EXISTS 守卫，重复执行不产生重复数据；
--   2. 三张表：interview_question（题库）/ interview_session（会话）/
--      interview_report（分析报告，uk_report_session 唯一约束兜底防重复报告）。
-- ============================================================================

CREATE TABLE IF NOT EXISTS interview_question (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  subject VARCHAR(64) NOT NULL COMMENT '408/英语/综合',
  category VARCHAR(32) NOT NULL COMMENT '自我介绍/专业/项目/英语口语/综合素质',
  content VARCHAR(1000) NOT NULL,
  reference_points VARCHAR(2000) NULL COMMENT '评分参考要点，不返回学生',
  difficulty VARCHAR(16) NOT NULL DEFAULT 'MEDIUM',
  prepare_seconds INT NOT NULL DEFAULT 15,
  answer_seconds INT NOT NULL DEFAULT 120,
  publish_status VARCHAR(20) NOT NULL DEFAULT 'PUBLISHED',
  create_time DATETIME NOT NULL,
  KEY idx_iq_subject (subject, category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='复试题库';

CREATE TABLE IF NOT EXISTS interview_session (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  media_file_id BIGINT NULL,
  duration_seconds INT NULL,
  status VARCHAR(20) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/UPLOADED/ANALYZING/FINISHED/FAILED',
  fail_reason VARCHAR(500) NULL,
  started_at DATETIME NULL,
  submitted_at DATETIME NULL,
  create_time DATETIME NOT NULL,
  update_time DATETIME NOT NULL,
  KEY idx_is_user (user_id, create_time),
  KEY idx_is_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='复试面试会话';

CREATE TABLE IF NOT EXISTS interview_report (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  session_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  total_score DECIMAL(5,2) NOT NULL,
  logic_score DECIMAL(5,2) NULL,
  completeness_score DECIMAL(5,2) NULL,
  expression_score DECIMAL(5,2) NULL,
  professional_score DECIMAL(5,2) NULL,
  transcript MEDIUMTEXT NULL,
  sentence_feedback JSON NULL,
  suggestions JSON NULL,
  speak_rate DECIMAL(6,2) NULL COMMENT '字/分钟',
  filler_count INT NULL,
  long_pause_count INT NULL,
  model_name VARCHAR(64) NULL,
  create_time DATETIME NOT NULL,
  UNIQUE KEY uk_report_session (session_id),
  KEY idx_report_user (user_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='复试分析报告';

-- ============================================================================
-- Seed 1：演示账号 student_demo 预建
--
-- 【组长 review 注意——迁移顺序】V34 在 V36（组长的统一测试账号 seed）之前执行，
-- 跑到这里时 student_demo 尚不存在。因此本迁移先用与 V36 完全相同的
-- username / BCrypt hash / nickname / email 预建该账号并绑 STUDENT 角色；
-- V36 之后执行时，其 INSERT IGNORE 会因 sys_user.username 唯一键自动忽略，
-- 不会产生第二个账号，也不影响 V36 其余 seed 的 @uid 取值。
-- hash 与 V36 逐字一致（student_demo / student123），此处不新造密码。
-- ============================================================================
INSERT IGNORE INTO sys_user (username, password_hash, nickname, email, status)
VALUES ('student_demo',
        '$2a$10$gSyZrYk0cheWoJAL5CtD9.gZtDjNDu6g7zc/3NLOvD6uhjW5flAGm',
        '演示学生', 'student_demo@example.com', 1);

INSERT IGNORE INTO sys_user_role (user_id, role_id)
SELECT u.id, r.id
FROM sys_user u
JOIN sys_role r ON r.role_code = 'STUDENT'
WHERE u.username = 'student_demo';

SET @uid = (SELECT id FROM sys_user WHERE username = 'student_demo');

-- ============================================================================
-- Seed 2：复试题库 16 道，覆盖五类 category，reference_points 只入库、不返回学生。
-- 幂等守卫：按 content 全文匹配 NOT EXISTS，重复执行不涨行。
-- ============================================================================
INSERT INTO interview_question
  (subject, category, content, reference_points, difficulty, prepare_seconds, answer_seconds, publish_status, create_time)
SELECT t.subject, t.category, t.content, t.reference_points, t.difficulty,
       t.prepare_seconds, t.answer_seconds, 'PUBLISHED', NOW()
FROM (
  SELECT '综合' AS subject, '自我介绍' AS category,
         '请用一分钟做中文自我介绍，包含本科背景、专业排名与报考方向。' AS content,
         '要点：1) 30 秒内讲清姓名/学校/专业；2) 给出可验证的成绩或排名数据；3) 报考方向与个人经历有逻辑关联；4) 语速平稳、无长时间停顿；5) 时间控制在 60±10 秒。' AS reference_points,
         'MEDIUM' AS difficulty, 15 AS prepare_seconds, 120 AS answer_seconds
  UNION ALL SELECT '综合', '自我介绍',
         '请介绍你本科阶段最擅长的一门专业课，并说明你如何深入学习它。',
         '要点：1) 明确课程名与成绩佐证；2) 讲出 beyond 课堂的自学路径（书籍/项目/竞赛）；3) 能举一个具体知识点说明理解深度；4) 与报考方向的衔接。',
         'MEDIUM', 15, 120
  UNION ALL SELECT '综合', '自我介绍',
         '为什么选择报考我们学校这个专业？请结合你的经历回答。',
         '要点：1) 对目标院校/学科有具体了解（方向、导师、平台），不是空泛夸赞；2) 动机与自身经历、能力匹配；3) 有清晰的读研规划；4) 避免只谈就业前景。',
         'MEDIUM', 15, 150
  UNION ALL SELECT '408', '专业',
         '请讲一下快速排序的原理、时间复杂度和最坏情况，以及工程中如何避免最坏情况。',
         '要点：1) 分治+基准元素划分讲清楚；2) 平均 O(nlogn)、最坏 O(n^2) 及触发条件（近似有序+固定基准）；3) 随机化基准/三数取中/小区间切插入排序；4) 可加分：与堆排/归并的稳定性对比。',
         'MEDIUM', 15, 180
  UNION ALL SELECT '408', '专业',
         '请说明进程和线程的区别，以及上下文切换的开销来自哪里。',
         '要点：1) 资源分配单位 vs 调度单位；2) 线程共享地址空间、切换代价更低；3) 进程切换要换页表/刷 TLB，线程切换主要保存恢复寄存器；4) 用户态线程与内核态线程的区别可加分。',
         'MEDIUM', 15, 180
  UNION ALL SELECT '408', '专业',
         '请解释虚拟存储中的页面置换算法，并说明 Belady 异常是什么、哪种算法会出现。',
         '要点：1) OPT/FIFO/LRU/Clock 至少讲三种；2) Belady 异常：物理块增加缺页反而上升；3) FIFO 会出现、LRU 属于栈式算法不会；4) 能结合二次机会/Clock 讲工程折衷可加分。',
         'HARD', 15, 180
  UNION ALL SELECT '408', '专业',
         '请讲一下 TCP 三次握手和四次挥手的过程，为什么握手是三次而不是两次。',
         '要点：1) SYN/ACK 序号与状态迁移正确；2) 两次握手无法防止历史连接、无法同步双方初始序号；3) 四次挥手中 TIME_WAIT 的存在意义（2MSL）；4) 表达有条理、不背课文。',
         'MEDIUM', 15, 180
  UNION ALL SELECT '408', '专业',
         '请说明 B+ 树的结构特点，以及它为什么适合作为数据库索引和文件系统的组织方式。',
         '要点：1) 非叶节点只存键、叶子链表串联；2) 矮胖树减少磁盘 IO、叶子链表利于范围查询；3) 与 B 树对比（数据全在叶子、查询稳定）；4) 能结合 InnoDB 聚簇索引可加分。',
         'HARD', 15, 180
  UNION ALL SELECT '综合', '项目',
         '请介绍一个你最有代表性的项目经历：你的角色、技术难点和解决过程。',
         '要点：1) STAR 结构（背景/任务/行动/结果）；2) 难点具体到技术点而不是"很难"；3) 有量化结果（性能/用户量/评分）；4) 能回答追问细节，说明真实做过。',
         'MEDIUM', 15, 180
  UNION ALL SELECT '综合', '项目',
         '你在项目里做过哪些性能优化？请用具体数据说明优化前后的差异。',
         '要点：1) 先定位后优化（profiling/慢查询日志）；2) 手段具体：缓存/索引/批处理/并发等；3) 前后数据可验证；4) 能讲清优化引入的代价与权衡。',
         'HARD', 15, 180
  UNION ALL SELECT '综合', '项目',
         '如果团队成员在技术方案上和你有严重分歧，你会怎么处理？',
         '要点：1) 先对齐目标与约束而不是争对错；2) 用原型/数据/评审验证方案；3) 尊重决策机制，执行时不打折扣；4) 有真实事例支撑可加分。',
         'MEDIUM', 15, 150
  UNION ALL SELECT '英语', '英语口语',
         'Please introduce your hometown in English.',
         '要点：1) 60 秒以上连贯输出；2) 发音清晰、基本语法正确；3) 有具体细节（location/food/culture）而非模板句堆砌；4) 卡顿后能自我修复。',
         'MEDIUM', 15, 120
  UNION ALL SELECT '英语', '英语口语',
         'Why do you want to pursue a master\'s degree? Please answer in English.',
         '要点：1) 动机分层（学术兴趣/职业规划）；2) 时态与主谓一致基本正确；3) 与报考专业有具体衔接；4)  fluency 优先于华丽词汇。',
         'MEDIUM', 15, 120
  UNION ALL SELECT '英语', '英语口语',
         'Please describe an unforgettable experience during your university life in English.',
         '要点：1) 叙事结构完整（起因/经过/影响）；2) 过去时态使用正确；3) 有情感与反思表达；4) 能应对考官 follow-up 提问。',
         'HARD', 15, 150
  UNION ALL SELECT '综合', '综合素质',
         '谈谈你读研期间的学习与科研规划，越具体越好。',
         '要点：1) 分阶段（课程/文献/课题）；2) 提到读文献与复现能力训练；3) 与目标院校方向匹配；4) 有可执行的近期目标而非空谈理想。',
         'MEDIUM', 15, 180
  UNION ALL SELECT '综合', '综合素质',
         '请说说你最大的优点和缺点，各举一个具体例子。',
         '要点：1) 优点与科研/团队协作相关且有事例；2) 缺点是真实但可改进的，不回避也不凡尔赛；3) 给出正在采取的改进行动；4) 表达真诚、结构清晰。',
         'MEDIUM', 15, 150
) t
WHERE NOT EXISTS (
  SELECT 1 FROM interview_question iq WHERE iq.content = t.content
);

-- ============================================================================
-- Seed 3：student_demo 一条 FINISHED 会话 + 一份完整分析报告
-- media_file_id 置 NULL：演示占位。真实会话此处是 file_object.id，
-- 演示数据不伪造外键指向不存在的文件，报告数据本身完整可用。
-- ============================================================================
SET @qid = (SELECT id FROM interview_question
            WHERE content = '请用一分钟做中文自我介绍，包含本科背景、专业排名与报考方向。'
            LIMIT 1);

INSERT INTO interview_session
  (user_id, question_id, media_file_id, duration_seconds, status, fail_reason,
   started_at, submitted_at, create_time, update_time)
SELECT @uid, @qid, NULL, 62, 'FINISHED', NULL,
       DATE_SUB(NOW(), INTERVAL 2 DAY),
       DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 62 SECOND),
       DATE_SUB(NOW(), INTERVAL 2 DAY),
       DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 90 SECOND)
FROM DUAL
WHERE @uid IS NOT NULL AND @qid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM interview_session s
    WHERE s.user_id = @uid AND s.question_id = @qid AND s.status = 'FINISHED'
  );

SET @sid = (SELECT id FROM interview_session
            WHERE user_id = @uid AND question_id = @qid AND status = 'FINISHED'
            ORDER BY id LIMIT 1);

-- 报告：总分 72.50，四维 75/68/78/69；model_name 为 vision-service 实际部署的
-- faster-whisper 模型（small int8 量化）。sentence_feedback / suggestions 为 JSON 列。
INSERT INTO interview_report
  (session_id, user_id, total_score, logic_score, completeness_score, expression_score,
   professional_score, transcript, sentence_feedback, suggestions,
   speak_rate, filler_count, long_pause_count, model_name, create_time)
SELECT @sid, @uid, 72.50, 75.00, 68.00, 78.00, 69.00,
       '各位老师好，我叫陈晨，本科就读于西南科技大学计算机科学与技术专业，专业排名前百分之十五。嗯，学业方面，我连续两年获得校级奖学金，数据结构与操作系统两门核心课都在九十分以上。然后项目经历上，我主导开发过一个校园二手交易平台，负责后端架构设计和数据库优化，上线后服务了大概两千名同学。那个，这段经历让我对高并发场景下的缓存和索引设计有了实际的理解。最后说一下报考动机，贵校在人工智能与大数据方向积累深厚，我希望读研期间能参与相关课题，把工程能力和研究能力结合起来。以上就是我的自我介绍，谢谢各位老师。',
       JSON_ARRAY(
         JSON_OBJECT('startMs', 0, 'endMs', 18000,
                     'text', '各位老师好，我叫陈晨，本科就读于西南科技大学计算机科学与技术专业，专业排名前百分之十五。',
                     'issue', '开场信息密度合适，但语速偏快，建议给考官留出记录时间',
                     'level', 'INFO'),
         JSON_OBJECT('startMs', 31000, 'endMs', 44000,
                     'text', '然后项目经历上，我主导开发过一个校园二手交易平台……那个，这段经历让我对高并发场景下的缓存和索引设计有了实际的理解。',
                     'issue', '本段出现「然后」「那个」等口头禅 6 次，且有一处超过 2 秒的长停顿，影响表达流畅度',
                     'level', 'WARN'),
         JSON_OBJECT('startMs', 55000, 'endMs', 62000,
                     'text', '以上就是我的自我介绍，谢谢各位老师。',
                     'issue', '收尾仓促，缺少对读研规划的一句话收束，完整性略欠',
                     'level', 'WARN')
       ),
       JSON_ARRAY(
         '把「然后/嗯/那个」等口头禅替换为短暂停顿，全场 11 次偏多，建议对着录音做脱敏练习',
         '项目经历部分用 STAR 结构压缩到 40 秒以内，突出量化结果（用户量、性能提升幅度）',
         '补一句报考方向与自身经历的衔接作为收尾，让自我介绍形成「背景—能力—动机」闭环'
       ),
       268.00, 11, 2, 'small-int8',
       DATE_ADD(DATE_SUB(NOW(), INTERVAL 2 DAY), INTERVAL 90 SECOND)
FROM DUAL
WHERE @sid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM interview_report r WHERE r.session_id = @sid
  );
