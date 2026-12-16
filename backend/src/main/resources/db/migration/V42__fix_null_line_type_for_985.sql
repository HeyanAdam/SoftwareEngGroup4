-- V42: 修正自划线院校“无数据”被误标为国家线的问题
-- V40 把 retest_line 为空的记录统一标成 NATIONAL，但对 985 自划线院校而言
-- “没有收录院线”不等于“执行国家线”。这里把 985 中仍无院线的记录改回未收录（NULL），
-- 前端据此显示「待核实」，不会出现「四川大学 计算机技术 264 分」这种明显错误的展示。

UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`line_type` = NULL
WHERE st.`year` = 2026
  AND st.`retest_line` IS NULL
  AND s.`level` = '985';
