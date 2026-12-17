-- V47: 补齐四川、重庆、北京、天津四地区 2026 年复试分数线
-- 原则：
--   1) 自划线/自主确定院线的院校，只写学院官网细则里明写的分数，source_url 指向该细则原文；
--   2) 执行国家线的院校（原 line_type=NATIONAL），写 2026 年工学门类 A 类国家线 264 分，
--      source_url 指向教育部公布的《2026 年全国硕士研究生招生考试考生进入复试的初试成绩基本要求》；
--   3) 未公开院线的 985 专硕（中央民族、北航/北理/川大/重大 085404 等）保持 NULL 待核实，不猜数；
--   4) 全部为幂等 UPDATE，可重复执行。

-- ---------- 一、三所北京高校 2026 年计算机技术（085404）院线 ----------
-- 北邮计算机学院 2026 复试细则：085404 总分 345
UPDATE school_admission_stat t
    JOIN school_major m ON m.id = t.school_major_id
    JOIN school s ON s.id = m.school_id
SET t.retest_line = 345,
    t.line_type = 'RETEST',
    t.source_url = 'https://scs.bupt.edu.cn/info/1020/4332.htm'
WHERE t.year = 2026
  AND m.major_code = '085404'
  AND s.name = '北京邮电大学';

-- 北航计算机学院 2026 复试资格基本线：085404 计算机技术（全日制/非全日制）总分 310
UPDATE school_admission_stat t
    JOIN school_major m ON m.id = t.school_major_id
    JOIN school s ON s.id = m.school_id
SET t.retest_line = 310,
    t.line_type = 'RETEST',
    t.source_url = 'https://scse.buaa.edu.cn/__local/8/38/79/41D1F7F16DAF64E05FE319F3BCB_5CADC56F_34C27.pdf'
WHERE t.year = 2026
  AND m.major_code = '085404'
  AND s.name = '北京航空航天大学';

-- 北理计算机学院 2026 复试通知：085404 总分 354，085405 总分 341
UPDATE school_admission_stat t
    JOIN school_major m ON m.id = t.school_major_id
    JOIN school s ON s.id = m.school_id
SET t.retest_line = 354,
    t.line_type = 'RETEST',
    t.source_url = 'https://cs.bit.edu.cn/tzgg/73af61ff989544648c966d7f9b8155ad.htm'
WHERE t.year = 2026
  AND m.major_code = '085404'
  AND s.name = '北京理工大学';

-- ---------- 二、四地区执行国家线的院校，补 2026 国家线分数 ----------
-- 2026 年工学门类（08）A 类考生总分 264，单科 35/53，来源为教育部原文 PDF。
UPDATE school_admission_stat t
    JOIN school_major m ON m.id = t.school_major_id
    JOIN school s ON s.id = m.school_id
SET t.retest_line = 264,
    t.source_url = 'http://www.moe.gov.cn/jyb_xwfb/gzdt_gzdt/s5987/202602/W020260228373276320816.pdf'
WHERE t.year = 2026
  AND t.line_type = 'NATIONAL'
  AND t.retest_line IS NULL
  AND s.province IN ('四川', '重庆', '北京', '天津');
