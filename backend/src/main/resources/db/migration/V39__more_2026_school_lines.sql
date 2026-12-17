-- V39：补录 2026 年三所院校的学院级复试线（V38 之后继续核实到的）
-- 口径同 V38：只写学院级已核实数值，官方来源优先

INSERT INTO `school_admission_stat`
  (`school_major_id`, `year`, `retest_line`, `national_line`, `source_url`, `create_time`, `update_time`)
SELECT m.id, 2026, 320, 264, 'http://www.cs.xjtu.edu.cn/info/1233/3809.htm', NOW(), NOW()
FROM `school_major` m JOIN `school` s ON s.id = m.school_id
WHERE s.name = '西安交通大学' AND m.major_code = '081200' AND m.deleted = 0
ON DUPLICATE KEY UPDATE `retest_line` = VALUES(`retest_line`),
  `national_line` = VALUES(`national_line`), `source_url` = VALUES(`source_url`), `update_time` = NOW();

INSERT INTO `school_admission_stat`
  (`school_major_id`, `year`, `retest_line`, `national_line`, `source_url`, `create_time`, `update_time`)
SELECT m.id, 2026, 376, 264, 'https://yzb.seu.edu.cn/_s117/2026/0324/c6689a559253/page.psp', NOW(), NOW()
FROM `school_major` m JOIN `school` s ON s.id = m.school_id
WHERE s.name = '东南大学' AND m.major_code = '081200' AND m.deleted = 0
ON DUPLICATE KEY UPDATE `retest_line` = VALUES(`retest_line`),
  `national_line` = VALUES(`national_line`), `source_url` = VALUES(`source_url`), `update_time` = NOW();

-- 哈工大计算学部 081200 复试线 385：学校官网只公布门类线（工学 310），
-- 学部线由新东方汇总表给出，来源等级低于官方细则，已在 source_url 标注
INSERT INTO `school_admission_stat`
  (`school_major_id`, `year`, `retest_line`, `national_line`, `source_url`, `create_time`, `update_time`)
SELECT m.id, 2026, 385, 264, 'https://m.koolearn.com/kaoyan/20260515/1945694.html', NOW(), NOW()
FROM `school_major` m JOIN `school` s ON s.id = m.school_id
WHERE s.name = '哈尔滨工业大学' AND m.major_code = '081200' AND m.deleted = 0
ON DUPLICATE KEY UPDATE `retest_line` = VALUES(`retest_line`),
  `national_line` = VALUES(`national_line`), `source_url` = VALUES(`source_url`), `update_time` = NOW();
