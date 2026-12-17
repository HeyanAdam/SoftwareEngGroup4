-- 补一条院校类真实通知：资讯页「院校」分类此前只有 4 条政策/考试类公告，
-- 既无法演示分类筛选，也没有带 school_id 的通知可验证 deepLink。
-- 来源：四川师范大学研究生院《四川师范大学2027年硕士研究生招生章程》（2026-10-03）
--      https://yjsc.sicnu.edu.cn/p/0/?StId=st_app_news_i_x639266264698418292
INSERT INTO kaoyan_notice
    (title, category, school_id, summary, content, source_url, publish_status, publish_at, author_id, create_time, update_time)
SELECT
    '四川师范大学 2027 年硕士研究生招生章程',
    'SCHOOL',
    71,
    '2027 年预计招收全日制硕士研究生约 2300 名、非全日制 200 余名，基本学制三年；招生专业与考试科目见招生专业目录。',
    '四川师范大学研究生院发布 2027 年硕士研究生招生章程（2026-10-03）。\n\n招生计划：2027 年预计招收全日制硕士研究生约 2300 名，非全日制硕士研究生 200 余名，退役大学生士兵计划约 6 名；目录公布的招生计划为预计人数，录取时按上级下达计划调整。\n\n基本学制：硕士研究生基本学制均为三年；非全日制仅招定向考生，学校不提供住宿。\n\n学费与奖助：按四川省物价局、财政厅、教育厅核定的标准收取，具体金额见招生专业目录；奖助体系参见《四川师范大学研究生奖助体系设置及管理办法》。\n\n原文：四川师范大学研究生院招生章程（2026-10-03）。',
    'https://yjsc.sicnu.edu.cn/p/0/?StId=st_app_news_i_x639266264698418292',
    'PUBLISHED',
    '2026-10-03 09:00:00',
    1,
    NOW(),
    NOW()
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM kaoyan_notice
    WHERE source_url = 'https://yjsc.sicnu.edu.cn/p/0/?StId=st_app_news_i_x639266264698418292'
);
