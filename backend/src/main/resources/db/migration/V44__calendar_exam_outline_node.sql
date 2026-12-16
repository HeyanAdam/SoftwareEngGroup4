-- 手册 6.3 的节点清单里有「大纲」，V33/V37 的 9 条节点漏了这一类，这里补上（可重复执行）。
-- 依据：2027 考研统考大纲已于 2026 年 9 月中旬发布（中国教育在线 2026-10-26 报道，
--      http://www.eol.cn/kaoshi/ky/zx/202610/t20261026_2786591.shtml），
--      具体发布日官方未提前公告，这里按中旬记 9 月 15 日，正文已注明「以官方公告为准」。
INSERT INTO kaoyan_calendar
    (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
SELECT
    2027,
    '考试大纲',
    '2027 考研统考大纲发布',
    '2026-09-15',
    NULL,
    '教育部教育考试院统考大纲（政治、英语、数学、计算机学科专业基础 408 等）于 2026 年 9 月中旬发布，具体日期以官方公告为准。大纲到手先核对三件事：科目代码是否变更、考点有无增删、参考书目是否更新。',
    NULL,
    'PUBLISHED',
    NOW(),
    NOW()
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1 FROM kaoyan_calendar WHERE year = 2027 AND stage = '考试大纲'
);
