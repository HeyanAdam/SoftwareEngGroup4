-- V40: 扩展计算机相关专业 + 补齐 2026 真实院线/校线 + 引入分数线口径字段
-- 说明：
--   1. line_type 区分三类口径，避免把「学校门类线」当成「院系复试线」展示：
--      RETEST  = 学院（系）公布的专业复试线
--      SCHOOL  = 学校公布的门类（工学 08 / 电子信息 0854）基本线，院系可上浮
--      NATIONAL= 未自划线院校执行的国家线（工学 A 类 264）
--   2. 所有分数均来自 2026 年官方公告，source_url 逐条可查，不使用估算值。
--   3. 语句幂等：重复执行不会产生重复专业或重复年度记录。

ALTER TABLE `school_admission_stat`
    ADD COLUMN `line_type` varchar(16) DEFAULT NULL
        COMMENT 'RETEST=院系复试线, SCHOOL=学校门类线, NATIONAL=国家线' AFTER `national_line`;

UPDATE `school_admission_stat`
SET `line_type` = IF(`retest_line` IS NOT NULL, 'RETEST', 'NATIONAL')
WHERE `line_type` IS NULL;

-- ============================================================
-- 一、新增计算机相关专业（真实招生专业目录）
-- ============================================================

-- 南京大学 计算机学院
INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'083500','软件工程','ACADEMIC','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='南京大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='083500' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085404','计算机技术','PROFESSIONAL','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='南京大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085404' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085405','软件工程','PROFESSIONAL','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='南京大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085405' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085412','网络与信息安全','PROFESSIONAL','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='南京大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085412' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085410','人工智能','PROFESSIONAL','智能科学与技术学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='南京大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085410' AND m.`deleted`=0);

-- 东南大学 计算机科学与工程学院
INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'083500','软件工程','ACADEMIC','计算机科学与工程学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='东南大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='083500' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085404','计算机技术','PROFESSIONAL','计算机科学与工程学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='东南大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085404' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085410','人工智能','PROFESSIONAL','计算机科学与工程学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='东南大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085410' AND m.`deleted`=0);

-- 大连理工大学 计算机科学与技术学院
INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085404','计算机技术','PROFESSIONAL','计算机科学与技术学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='大连理工大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085404' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085410','人工智能','PROFESSIONAL','计算机科学与技术学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='大连理工大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085410' AND m.`deleted`=0);

-- 北京理工大学 计算机学院
INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085404','计算机技术','PROFESSIONAL','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='北京理工大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085404' AND m.`deleted`=0);

INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'085405','软件工程','PROFESSIONAL','计算机学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='北京理工大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='085405' AND m.`deleted`=0);

-- 电子科技大学 网络空间安全
INSERT INTO `school_major` (`school_id`,`major_code`,`major_name`,`degree_type`,`college_name`,`deleted`,`create_time`,`update_time`)
SELECT s.`id`,'083900','网络空间安全','ACADEMIC','计算机科学与工程学院',0,NOW(),NOW() FROM `school` s
WHERE s.`name`='电子科技大学' AND s.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_major` m WHERE m.`school_id`=s.`id` AND m.`major_code`='083900' AND m.`deleted`=0);

-- ============================================================
-- 二、新增专业的 2026 年院系复试线（RETEST，官方公告原文）
-- ============================================================

-- 南京大学计算机学院 2026 复试分数线（081200=371 / 083500=320 / 085404=367 / 085405=338 / 085412=335）
SET @src_nju_cs = 'https://static.kaoyan.cn/file/2026/03/18/cbb2122e313fb6ca5a56b053dd2d14ca.pdf';
-- 南京大学智能科学与技术学院 2026 复试分数线（081200=368 / 085410=380）
SET @src_nju_is = 'https://is.nju.edu.cn/_upload/article/files/76/f4/7198658941fb949976ad54dbf1f2/0b78779b-9109-4ae9-8946-88e24b661768.pdf';
-- 东南大学 2026 硕士复试分数线（院系线）
SET @src_seu = 'https://yzb.seu.edu.cn/_s117/2026/0324/c6689a559253/page.psp';
-- 大连理工大学计算机学院 2026 复试录取办法
SET @src_dlut = 'https://cs.dlut.edu.cn/info/1256/6000.htm';
-- 北京理工大学计算机学院 2026 复试通知
SET @src_bit = 'https://cs.bit.edu.cn/tzgg/73af61ff989544648c966d7f9b8155ad.htm';
-- 电子科技大学计算机学院 2026 复试分数线
SET @src_uestc = 'https://www.scse.uestc.edu.cn/info/1042/17932.htm';

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,320,264,@src_nju_cs,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='南京大学' AND m.`major_code`='083500' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,367,264,@src_nju_cs,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='南京大学' AND m.`major_code`='085404' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,338,264,@src_nju_cs,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='南京大学' AND m.`major_code`='085405' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,335,264,@src_nju_cs,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='南京大学' AND m.`major_code`='085412' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,380,264,@src_nju_is,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='南京大学' AND m.`major_code`='085410' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,355,264,@src_seu,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='东南大学' AND m.`major_code`='083500' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,344,264,@src_seu,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='东南大学' AND m.`major_code`='085404' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,347,264,@src_seu,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='东南大学' AND m.`major_code`='085410' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,300,264,@src_dlut,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='大连理工大学' AND m.`major_code`='085404' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,300,264,@src_dlut,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='大连理工大学' AND m.`major_code`='085410' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,354,264,@src_bit,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='北京理工大学' AND m.`major_code`='085404' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,341,264,@src_bit,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='北京理工大学' AND m.`major_code`='085405' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

INSERT INTO `school_admission_stat` (`school_major_id`,`year`,`retest_line`,`national_line`,`source_url`,`line_type`,`create_time`,`update_time`)
SELECT m.`id`,2026,320,264,@src_uestc,'RETEST',NOW(),NOW()
FROM `school_major` m JOIN `school` s ON m.`school_id`=s.`id`
WHERE s.`name`='电子科技大学' AND m.`major_code`='083900' AND m.`deleted`=0
  AND NOT EXISTS (SELECT 1 FROM `school_admission_stat` st WHERE st.`school_major_id`=m.`id` AND st.`year`=2026);

-- ============================================================
-- 三、已有专业的 2026 院系线回填（补上此前缺的计算机学院口径）
-- ============================================================

-- 南京大学计算机学院 081200 = 371（此前空缺，勿再使用智能学院 368 作为“计算机”口径）
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=371, st.`national_line`=264, st.`source_url`=@src_nju_cs, st.`line_type`='RETEST'
WHERE s.`name`='南京大学' AND m.`major_code`='081200' AND st.`year`=2026;

-- 大连理工大学 081200 = 300
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=300, st.`national_line`=264, st.`source_url`=@src_dlut, st.`line_type`='RETEST'
WHERE s.`name`='大连理工大学' AND m.`major_code`='081200' AND st.`year`=2026;

-- 北京理工大学 081200 = 338
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=338, st.`national_line`=264, st.`source_url`=@src_bit, st.`line_type`='RETEST'
WHERE s.`name`='北京理工大学' AND m.`major_code`='081200' AND st.`year`=2026;

-- ============================================================
-- 四、985 自划线院校：学校门类线（SCHOOL，非院系线，院系可上浮）
--     学硕 081200 取工学[08]门类线；专硕 085404 取电子信息[0854]类线。
--     官方未公布对应门类线者保持 NULL（前端显示“待核实”），不做推算。
-- ============================================================

-- 清华大学 工学 330 / 电子信息 330
SET @src_thu = 'https://yz.tsinghua.edu.cn/__local/1/98/E1/D00338C3A75048AC675C77F3DC3_913B3402_64B81.pdf';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=330, st.`national_line`=264, st.`source_url`=@src_thu, st.`line_type`='SCHOOL'
WHERE s.`name`='清华大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 天津大学 工学 315 / 电子信息 315
SET @src_tju = 'https://yzb.tju.edu.cn/xwzx/zxxx/202603/t20260313_324567.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=315, st.`national_line`=264, st.`source_url`=@src_tju, st.`line_type`='SCHOOL'
WHERE s.`name`='天津大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 南开大学 工学 290 / 电子信息 290
SET @src_nku = 'https://yzb.nankai.edu.cn/_t60/2026/0313/c2574a590788/page.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=290, st.`national_line`=264, st.`source_url`=@src_nku, st.`line_type`='SCHOOL'
WHERE s.`name`='南开大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 东北大学 工学 315（工学照顾专业 285）
SET @src_neu = 'https://app.xinhuanet.com/news/article.html?articleId=5e0be05654843b7606465046b278f24f';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=315, st.`national_line`=264, st.`source_url`=@src_neu, st.`line_type`='SCHOOL'
WHERE s.`name`='东北大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 西北工业大学 工学 310（照顾 300）/ 电子信息 310
SET @src_nwpu = 'https://yzb.nwpu.edu.cn/info/1174/10178.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=310, st.`national_line`=264, st.`source_url`=@src_nwpu, st.`line_type`='SCHOOL'
WHERE s.`name`='西北工业大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 山东大学 工学 310 / 电子信息 320
SET @src_sdu = 'https://yz.sdu.edu.cn/fabuban_shandongdaxue2026nianshuoshiyanjiushengzhaoshengkaoshikaoshengjinrufushidechushichengjijibenyaoqiu.pdf';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=IF(m.`major_code`='081200',310,320), st.`national_line`=264, st.`source_url`=@src_sdu, st.`line_type`='SCHOOL'
WHERE s.`name`='山东大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 华南理工大学 工学 305
SET @src_scut = 'https://yz.scut.edu.cn/2026/0313/c30111a619995/page.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=305, st.`national_line`=264, st.`source_url`=@src_scut, st.`line_type`='SCHOOL'
WHERE s.`name`='华南理工大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 湖南大学 工学 305
SET @src_hnu = 'https://gra.hnu.edu.cn/info/1075/10381.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=305, st.`national_line`=264, st.`source_url`=@src_hnu, st.`line_type`='SCHOOL'
WHERE s.`name`='湖南大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 复旦大学 工学 300 / 电子信息 300
SET @src_fdu = 'https://gsao.fudan.edu.cn/c8/9f/c15014a772255/page.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=300, st.`national_line`=264, st.`source_url`=@src_fdu, st.`line_type`='SCHOOL'
WHERE s.`name`='复旦大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 上海交通大学 工学 315 / 电子信息 315
SET @src_sjtu = 'https://yzb.sjtu.edu.cn/post/3503';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=315, st.`national_line`=264, st.`source_url`=@src_sjtu, st.`line_type`='SCHOOL'
WHERE s.`name`='上海交通大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 华中科技大学 工学 300
SET @src_hust = 'https://yzst.chsi.com.cn/kyzx/fsfsx34/202603/20260316/2293450423.html';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=300, st.`national_line`=264, st.`source_url`=@src_hust, st.`line_type`='SCHOOL'
WHERE s.`name`='华中科技大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 厦门大学 工学（学硕）270 / 电子信息（专硕）300
SET @src_xmu = 'https://zs.xmu.edu.cn/info/1174/35512.htm';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=IF(m.`major_code`='081200',270,300), st.`national_line`=264, st.`source_url`=@src_xmu, st.`line_type`='SCHOOL'
WHERE s.`name`='厦门大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 中国农业大学 工学 310
SET @src_cau = 'https://yz.cau.edu.cn/art/2026/3/18/art_41740_1102881.html';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=310, st.`national_line`=264, st.`source_url`=@src_cau, st.`line_type`='SCHOOL'
WHERE s.`name`='中国农业大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- 北京师范大学 工学 280
SET @src_bnu = 'https://yz.bnu.edu.cn/detail/4d8c545c-ed55-4ca2-8cb9-56fb80b0e820';
UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`retest_line`=280, st.`national_line`=264, st.`source_url`=@src_bnu, st.`line_type`='SCHOOL'
WHERE s.`name`='北京师范大学' AND st.`year`=2026 AND st.`retest_line` IS NULL;

-- ============================================================
-- 五、专业口径收敛：同一院校同名不同码的专业补齐展示名
-- ============================================================
UPDATE `school_major` SET `major_name`='计算机科学与技术' WHERE `major_code`='081200' AND (`major_name` IS NULL OR `major_name`='');
UPDATE `school_major` SET `major_name`='软件工程' WHERE `major_code` IN ('083500','085405') AND (`major_name` IS NULL OR `major_name`='');
UPDATE `school_major` SET `major_name`='计算机技术' WHERE `major_code`='085404' AND (`major_name` IS NULL OR `major_name`='');
UPDATE `school_major` SET `major_name`='人工智能' WHERE `major_code`='085410' AND (`major_name` IS NULL OR `major_name`='');
UPDATE `school_major` SET `major_name`='网络与信息安全' WHERE `major_code`='085412' AND (`major_name` IS NULL OR `major_name`='');
UPDATE `school_major` SET `major_name`='网络空间安全' WHERE `major_code`='083900' AND (`major_name` IS NULL OR `major_name`='');

-- ============================================================
-- 六、985 自划线院校「未收录院线」不标国家线（原 V42 并入，2026-12-17）
--     上面第 14 行的兜底把 retest_line 为空的记录统一标成 NATIONAL，
--     但 985 自划线院校「没有收录院线」不等于「执行国家线」。
--     此处把这些记录改回 NULL，前端显示「待核实」，避免出现
--     「四川大学 计算机技术 264 分」这类明显错误的展示。
--     必须放在本文件所有 insert/update 之后执行，才是最终状态。
-- ============================================================

UPDATE `school_admission_stat` st
JOIN `school_major` m ON st.`school_major_id`=m.`id`
JOIN `school` s ON m.`school_id`=s.`id`
SET st.`line_type` = NULL
WHERE st.`year` = 2026
  AND st.`retest_line` IS NULL
  AND s.`level` = '985';
