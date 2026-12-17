-- V46: 修正历史年份「未核实院线」被误标为「按国家线」，并补两处有官方原文的数据
--
-- 问题：2024/2025 有一批 985/211 记录 line_type='NATIONAL' 且 retest_line 为空，
--       前端会显示「该校按国家线进复试」。对自划线院校和热门 985 来说这是错误结论，
--       本质是「没查到」被写成了「确定按国家线」。这里统一改回 NULL（待核实），不编分数。
--
-- 补数据原则：只补学校官方页面能直接读到原话的数字；
--       第三方汇总（新东方/中公/天任/N诺等）互相矛盾（例如重大 2024 的 085404 有 330 和 355 两说），
--       不拿来当来源，宁可在库里保持「待核实」。

-- 1. 2024/2025：985/211/双一流 的「按国家线」记录改回待核实（retest_line 本来就是 NULL）
UPDATE school_admission_stat t
JOIN school_major m ON m.id = t.school_major_id
JOIN school s ON s.id = m.school_id
SET t.line_type = NULL,
    t.update_time = NOW()
WHERE t.year IN (2024, 2025)
  AND t.line_type = 'NATIONAL'
  AND t.retest_line IS NULL
  AND s.level IN ('985', '211', '双一流');

-- 2. 四川大学 2024 081200：310 是学校工学门类线，不是学院复试线，口径改成 SCHOOL，来源换成研究生院官方页
UPDATE school_admission_stat
SET line_type = 'SCHOOL',
    source_url = 'https://yz.scu.edu.cn/zsxx/Details/da48edca-404a-409b-b783-f072b0ee8f8f',
    update_time = NOW()
WHERE school_major_id = 8 AND year = 2024;

-- 3. 四川大学 2025 085404：计算机学院 2025 复试通知写明「其它专业按校线执行」，
--    研究生院 2025 基本要求里 0854 电子信息（不含 085405）为 345
UPDATE school_admission_stat
SET retest_line = 345,
    line_type = 'SCHOOL',
    source_url = 'https://yz.scu.edu.cn/zsxx/Details/ac262069-b40b-48c5-8d4d-47b9a672b96a',
    update_time = NOW()
WHERE school_major_id = 39 AND year = 2025;
