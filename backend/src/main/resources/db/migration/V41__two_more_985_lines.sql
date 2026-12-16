-- V41: 再补两所 985 的 2026 分数线（人大校线、华东师大计算机学院线）
-- 数据均取自学校官方公告，未公布的院校保持 NULL，不推算。

-- 中国人民大学 工学[08] 学校线 325
SET @src_ruc = 'https://pgs.ruc.edu.cn/info/1062/3554.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=325, st.`national_line`=264, st.`source_url`=@src_ruc, st.`line_type`='SCHOOL'
WHERE s.`name`='中国人民大学' AND m.`major_code`='081200' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 华东师范大学 计算机科学与技术学院 2026：单科线按国家线，085404 计算机技术 264；
-- 学硕 081200 未在该院名单中单独划线，按国家线执行。
SET @src_ecnu = 'https://yjszs.ecnu.edu.cn/_upload/article/files/0a/0b/623bd1cf46ef96998a7b42a8b6c0/399e6790-cafb-4e1a-9b32-e3f13aee36b8.pdf';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=264, st.`national_line`=264, st.`source_url`=@src_ecnu, st.`line_type`='NATIONAL'
WHERE s.`name`='华东师范大学' AND m.`major_code`='081200' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 中国海洋大学 信息科学与工程学部 2026：081200=322、085404（本部）=364
SET @src_ouc = 'https://yz.ouc.edu.cn/_upload/article/files/ee/92/44c4f3e74993b19437d6078498b2/1636a55c-2149-4a61-b9f4-c1f78dab1a06.pdf';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=322, st.`national_line`=264, st.`source_url`=@src_ouc, st.`line_type`='RETEST'
WHERE s.`name`='中国海洋大学' AND m.`major_code`='081200' AND st.`year`=2026 AND st.`retest_line` IS NULL;

UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=364, st.`national_line`=264, st.`source_url`=@src_ouc, st.`line_type`='RETEST'
WHERE s.`name`='中国海洋大学' AND m.`major_code`='085404' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 西北农林科技大学 信息工程学院 2026 录取分数（官方“各专业录取分数线”）：
-- 081200 最高 321 / 最低 268 / 平均 292。该校不单独划院线，复试线执行国家线 264。
SET @src_nwsuaf = 'https://yz.nwsuaf.edu.cn/xxgk/lnlqfsxhz/9731828627fe4b8e85619b6efeabdb95.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`lowest_admitted_score`=268, st.`avg_admitted_score`=292,
    st.`national_line`=264, st.`source_url`=@src_nwsuaf, st.`line_type`='NATIONAL'
WHERE s.`name`='西北农林科技大学' AND m.`major_code`='081200' AND st.`year`=2026;
