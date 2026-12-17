-- V37: 院校库扩充 + 真实政策/考试通知 + 真实考研日历节点
-- 生成时间: 2026-12-16 12:55
-- 数据口径:
--   * 院校名称/省市/层次: 公开事实, 仅用于检索与筛选
--   * 分数线/招生人数: 一律不批量生成, 由后台按官方来源逐条录入
--   * 通知与日历: 均来自教育部/研招网/四川省教育考试院 2026 年公开公告, 附 source_url

-- 1. 通知表补 source_url（真实通知要能点回原文）
SET @col_exists := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'kaoyan_notice' AND COLUMN_NAME = 'source_url'
);
SET @ddl := IF(@col_exists = 0,
  'ALTER TABLE kaoyan_notice ADD COLUMN source_url varchar(500) NULL COMMENT ''原文链接'' AFTER content',
  'DO 0');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2. 清掉 V33 的演示/联调数据（含它生成的站内通知与 outbox 记录）
DELETE FROM user_notification WHERE dedup_key LIKE 'NOTICE:1:%' OR dedup_key LIKE 'NOTICE:2:%'
   OR dedup_key LIKE 'NOTICE:3:%' OR dedup_key LIKE 'NOTICE:4:%';
DELETE FROM sys_message_outbox WHERE biz_key IN ('NOTICE:1', 'NOTICE:2', 'NOTICE:3', 'NOTICE:4');
DELETE FROM kaoyan_notice WHERE id IN (1, 2, 3, 4);
DELETE FROM kaoyan_calendar;

-- 3. 院校库扩充：只补院校本身（名称/省市/层次为公开事实），专业与分数线不批量生成
INSERT IGNORE INTO school
  (name, province, city, level, school_type, intro, publish_status, deleted, create_time, update_time)
VALUES
  ('清华大学', '北京', '北京', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京大学', '北京', '北京', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国人民大学', '北京', '北京', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京航空航天大学', '北京', '北京', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京理工大学', '北京', '北京', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京师范大学', '北京', '北京', '985', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国农业大学', '北京', '北京', '985', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中央民族大学', '北京', '北京', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京交通大学', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京工业大学', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京科技大学', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京化工大学', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京林业大学', '北京', '北京', '211', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('首都师范大学', '北京', '北京', '双一流', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华北电力大学', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国矿业大学（北京）', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国石油大学（北京）', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国地质大学（北京）', '北京', '北京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京信息科技大学', '北京', '北京', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北方工业大学', '北京', '北京', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京工商大学', '北京', '北京', NULL, '财经', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('北京联合大学', '北京', '北京', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('复旦大学', '上海', '上海', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('同济大学', '上海', '上海', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海交通大学', '上海', '上海', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华东师范大学', '上海', '上海', '985', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海大学', '上海', '上海', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华东理工大学', '上海', '上海', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东华大学', '上海', '上海', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海理工大学', '上海', '上海', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海海事大学', '上海', '上海', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海师范大学', '上海', '上海', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('上海电力大学', '上海', '上海', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南开大学', '天津', '天津', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('天津大学', '天津', '天津', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('天津工业大学', '天津', '天津', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('天津理工大学', '天津', '天津', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('天津师范大学', '天津', '天津', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河北工业大学', '天津', '天津', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西南大学', '重庆', '重庆', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('重庆邮电大学', '重庆', '重庆', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('重庆交通大学', '重庆', '重庆', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('重庆师范大学', '重庆', '重庆', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西南交通大学', '四川', '成都', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西南财经大学', '四川', '成都', '211', '财经', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('四川农业大学', '四川', '雅安', '211', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('四川师范大学', '四川', '成都', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('成都理工大学', '四川', '成都', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西南石油大学', '四川', '成都', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('成都信息工程大学', '四川', '成都', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西华大学', '四川', '成都', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西南科技大学', '四川', '绵阳', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('成都大学', '四川', '成都', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西安交通大学', '陕西', '西安', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西北工业大学', '陕西', '西安', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西北农林科技大学', '陕西', '咸阳', '985', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西北大学', '陕西', '西安', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('长安大学', '陕西', '西安', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('陕西师范大学', '陕西', '西安', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西安理工大学', '陕西', '西安', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西安邮电大学', '陕西', '西安', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西安建筑科技大学', '陕西', '西安', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('武汉大学', '湖北', '武汉', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华中科技大学', '湖北', '武汉', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('武汉理工大学', '湖北', '武汉', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华中师范大学', '湖北', '武汉', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中南财经政法大学', '湖北', '武汉', '211', '财经', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国地质大学（武汉）', '湖北', '武汉', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华中农业大学', '湖北', '武汉', '211', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('湖北大学', '湖北', '武汉', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('武汉科技大学', '湖北', '武汉', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('武汉工程大学', '湖北', '武汉', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中南大学', '湖南', '长沙', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('湖南大学', '湖南', '长沙', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('国防科技大学', '湖南', '长沙', '985', '军事', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('湖南师范大学', '湖南', '长沙', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('湘潭大学', '湖南', '湘潭', '双一流', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('长沙理工大学', '湖南', '长沙', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('湖南科技大学', '湖南', '湘潭', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中南林业科技大学', '湖南', '长沙', NULL, '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京大学', '江苏', '南京', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东南大学', '江苏', '南京', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京航空航天大学', '江苏', '南京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京理工大学', '江苏', '南京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河海大学', '江苏', '南京', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京农业大学', '江苏', '南京', '211', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京师范大学', '江苏', '南京', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('苏州大学', '江苏', '苏州', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国矿业大学', '江苏', '徐州', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('江南大学', '江苏', '无锡', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京邮电大学', '江苏', '南京', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京信息工程大学', '江苏', '南京', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('江苏大学', '江苏', '镇江', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('扬州大学', '江苏', '扬州', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南京工业大学', '江苏', '南京', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南通大学', '江苏', '南通', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('浙江大学', '浙江', '杭州', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('杭州电子科技大学', '浙江', '杭州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('浙江工业大学', '浙江', '杭州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('浙江理工大学', '浙江', '杭州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('浙江师范大学', '浙江', '金华', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('宁波大学', '浙江', '宁波', '双一流', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('温州大学', '浙江', '温州', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('浙江工商大学', '浙江', '杭州', NULL, '财经', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中山大学', '广东', '广州', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华南理工大学', '广东', '广州', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('暨南大学', '广东', '广州', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华南师范大学', '广东', '广州', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华南农业大学', '广东', '广州', '双一流', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('深圳大学', '广东', '深圳', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('广东工业大学', '广东', '广州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('广州大学', '广东', '广州', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南方科技大学', '广东', '深圳', '双一流', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东莞理工学院', '广东', '东莞', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('山东大学', '山东', '济南', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国海洋大学', '山东', '青岛', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国石油大学（华东）', '山东', '青岛', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('山东科技大学', '山东', '青岛', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('青岛大学', '山东', '青岛', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('济南大学', '山东', '济南', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('山东师范大学', '山东', '济南', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('青岛理工大学', '山东', '青岛', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('厦门大学', '福建', '厦门', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('福州大学', '福建', '福州', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华侨大学', '福建', '泉州', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('福建师范大学', '福建', '福州', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('集美大学', '福建', '厦门', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('大连理工大学', '辽宁', '大连', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东北大学', '辽宁', '沈阳', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('大连海事大学', '辽宁', '大连', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('辽宁大学', '辽宁', '沈阳', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('沈阳工业大学', '辽宁', '沈阳', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('沈阳航空航天大学', '辽宁', '沈阳', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('大连大学', '辽宁', '大连', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('吉林大学', '吉林', '长春', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东北师范大学', '吉林', '长春', '211', '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('长春理工大学', '吉林', '长春', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('延边大学', '吉林', '延吉', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('哈尔滨工业大学', '黑龙江', '哈尔滨', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('哈尔滨工程大学', '黑龙江', '哈尔滨', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('东北林业大学', '黑龙江', '哈尔滨', '211', '农林', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('黑龙江大学', '黑龙江', '哈尔滨', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('哈尔滨理工大学', '黑龙江', '哈尔滨', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中国科学技术大学', '安徽', '合肥', '985', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('合肥工业大学', '安徽', '合肥', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('安徽大学', '安徽', '合肥', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('安徽师范大学', '安徽', '芜湖', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('安徽理工大学', '安徽', '淮南', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('郑州大学', '河南', '郑州', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河南大学', '河南', '开封', '双一流', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河南科技大学', '河南', '洛阳', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河南理工大学', '河南', '焦作', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华北水利水电大学', '河南', '郑州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('燕山大学', '河北', '秦皇岛', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河北大学', '河北', '保定', NULL, '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('河北师范大学', '河北', '石家庄', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('石家庄铁道大学', '河北', '石家庄', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('太原理工大学', '山西', '太原', '211', '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('山西大学', '山西', '太原', '双一流', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('中北大学', '山西', '太原', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南昌大学', '江西', '南昌', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('江西财经大学', '江西', '南昌', NULL, '财经', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('华东交通大学', '江西', '南昌', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('江西师范大学', '江西', '南昌', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('南昌航空大学', '江西', '南昌', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('广西大学', '广西', '南宁', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('桂林电子科技大学', '广西', '桂林', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('广西师范大学', '广西', '桂林', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('云南大学', '云南', '昆明', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('昆明理工大学', '云南', '昆明', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('云南师范大学', '云南', '昆明', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('贵州大学', '贵州', '贵阳', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('贵州师范大学', '贵州', '贵阳', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('兰州大学', '甘肃', '兰州', '985', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('兰州理工大学', '甘肃', '兰州', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西北师范大学', '甘肃', '兰州', NULL, '师范', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('内蒙古大学', '内蒙古', '呼和浩特', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('内蒙古工业大学', '内蒙古', '呼和浩特', NULL, '理工', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('新疆大学', '新疆', '乌鲁木齐', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('石河子大学', '新疆', '石河子', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('宁夏大学', '宁夏', '银川', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('青海大学', '青海', '西宁', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('海南大学', '海南', '海口', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW()),
  ('西藏大学', '西藏', '拉萨', '211', '综合', '计算机相关专业与近三年分数线以院校研究生院当年公布的招生目录、复试通知为准，未核实的数据不录入。', 'PUBLISHED', 0, NOW(), NOW());



-- 4. 新增院校的计算机科学与技术（081200）专业条目
--    只登记「该院系开设此专业」，不含考试科目与分数线：那些必须按当年招生目录逐条录入
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '清华大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国人民大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京航空航天大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国农业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中央民族大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京化工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京林业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '首都师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华北电力大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国矿业大学（北京）' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国石油大学（北京）' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国地质大学（北京）' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京信息科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北方工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京工商大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '北京联合大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '复旦大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '同济大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华东师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华东理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东华大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海海事大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '上海电力大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南开大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '天津大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '天津工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '天津理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '天津师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河北工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '重庆邮电大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '重庆交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '重庆师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西南交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '四川农业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '四川师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '成都理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西南石油大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '成都信息工程大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西华大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西南科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '成都大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西安交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西北工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西北农林科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西北大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '长安大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '陕西师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西安理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西安邮电大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西安建筑科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '武汉大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华中科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '武汉理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华中师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国地质大学（武汉）' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华中农业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '湖北大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '武汉科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '武汉工程大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '湖南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '国防科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '湖南师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '湘潭大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '长沙理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '湖南科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中南林业科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京航空航天大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河海大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京农业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '苏州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国矿业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '江南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京邮电大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京信息工程大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '江苏大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '扬州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南京工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '浙江大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '杭州电子科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '浙江工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '浙江理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '浙江师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '宁波大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '温州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '浙江工商大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中山大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华南理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '暨南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华南师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华南农业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '深圳大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '广东工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '广州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南方科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东莞理工学院' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '山东大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国海洋大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国石油大学（华东）' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '山东科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '青岛大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '济南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '山东师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '青岛理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '厦门大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '福州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华侨大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '福建师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '集美大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '大连理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东北大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '大连海事大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '辽宁大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '沈阳工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '沈阳航空航天大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '大连大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '吉林大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东北师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '长春理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '延边大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '哈尔滨工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '哈尔滨工程大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '东北林业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '黑龙江大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '哈尔滨理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中国科学技术大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '合肥工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '安徽大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '安徽师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '安徽理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '郑州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河南科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河南理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华北水利水电大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '燕山大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河北大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '河北师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '石家庄铁道大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '太原理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '山西大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '中北大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南昌大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '华东交通大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '江西师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '南昌航空大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '广西大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '桂林电子科技大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '广西师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '云南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '昆明理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '云南师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '贵州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '贵州师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '兰州大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '兰州理工大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西北师范大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '内蒙古大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '内蒙古工业大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '新疆大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '石河子大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '宁夏大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '青海大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '海南大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);
INSERT INTO school_major (school_id, major_code, major_name, degree_type, college_name, exam_subjects, deleted, create_time, update_time)
SELECT s.id, '081200', '计算机科学与技术', 'ACADEMIC', NULL, NULL, 0, NOW(), NOW() FROM school s
WHERE s.name = '西藏大学' AND s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM school_major m WHERE m.school_id = s.id AND m.major_code = '081200' AND m.deleted = 0);

-- 5. 真实通知（教育部 / 研招网 / 四川省教育考试院）
INSERT INTO kaoyan_notice (title, category, school_id, summary, content, source_url, publish_status, publish_at, author_id, create_time, update_time)
VALUES ('教育部印发《2027年全国硕士研究生招生工作管理规定》', 'POLICY', NULL, '2027 研考初试定于 2026 年 12 月 19 日至 20 日；网上报名 2026 年 10 月 15 日至 24 日，预报名 10 月 9 日至 12 日。', '教育部近日印发《2027年全国硕士研究生招生工作管理规定》，明确 2027 年全国硕士研究生招生初试时间为 2026 年 12 月 19 日至 20 日。

报名安排：网上报名 2026 年 10 月 15 日至 10 月 24 日，每日 9:00—22:00；预报名 2026 年 10 月 9 日至 10 月 12 日，具体安排由各省级教育招生考试机构确定并公布。

报名流程变化：研招网升级报名系统，报名照片改为通过学信网 App 在线拍摄上传；推进网上报名与网上确认一体化，考生填写报考信息后可一并提交核验材料。

所有考生须在规定时间内完成报名，逾期不补办。咨询活动：研招网 2026 年 9 月 26 日至 29 日开展 2027 年招生宣传咨询活动。

原文：教育部官网 2026-09-24 发布。', 'http://www.moe.gov.cn/jyb_xwfb/gzdt_gzdt/s5987/202609/t20260924_1451846.html', 'PUBLISHED', '2026-09-24 10:00:00', 1, NOW(), NOW());
INSERT INTO kaoyan_notice (title, category, school_id, summary, content, source_url, publish_status, publish_at, author_id, create_time, update_time)
VALUES ('2027 研考初试科目时间安排（研招网）', 'EXAM', NULL, '12 月 19 日上午政治/管综，下午外国语；12 月 20 日上午业务课一，下午业务课二。', '2027 年全国硕士研究生招生考试初试时间为 2026 年 12 月 19 日至 20 日，初试方式均为笔试，考试时间以北京时间为准。

12 月 19 日 8:30—11:30 思想政治理论或管理类综合能力；14:00—17:00 外国语。
12 月 20 日 8:30—11:30 业务课（一）或专业基础综合；14:00 开始 业务课（二）。

不在规定日期举行的考试一律不予承认；具体考试时间、科目与要求以报考点和招生单位公布为准。

原文：中国研究生招生信息网转载教育部公告（2026-09-24）。', 'https://yz.chsi.com.cn/kyzx/jybzc/202609/20260924/2293971512.html', 'PUBLISHED', '2026-09-24 10:30:00', 1, NOW(), NOW());
INSERT INTO kaoyan_notice (title, category, school_id, summary, content, source_url, publish_status, publish_at, author_id, create_time, update_time)
VALUES ('四川省 2027 年硕士研究生招生考试网上报名公告', 'POLICY', NULL, '四川考生报名费 180 元/人；应届本科毕业生原则上选择就读学校所在地报考点，全省 21 个市（州）均设报考点。', '四川省教育考试院发布 2027 年全国硕士研究生招生考试网上报名公告。

报名时间：2026 年 10 月 15 日至 24 日，每日 9:00—22:00；预报名 10 月 9 日至 12 日（10 月 9—10 日面向省内普通高校应届本科毕业生，10 月 11—12 日面向全省符合条件的考生）。

报考点选择：应届本科毕业生原则上选择就读学校所在地省级教育招生考试机构指定的报考点；其他考生选择工作或户籍所在地报考点，四川省内户籍考生不限制市（州）。

缴费：按川发改价格规〔2022〕484 号，四川省内报考点报名考试费 180 元/人，未缴费报名信息无效。

特别提醒：生成报名号后，「招生单位」「报考点」「考试方式」三项关键信息不允许修改。

原文：四川省教育考试院 2026-10-04 发布。', 'https://www.sceea.cn/Html/202610/Newsdetail_4975.html', 'PUBLISHED', '2026-10-04 13:00:00', 1, NOW(), NOW());
INSERT INTO kaoyan_notice (title, category, school_id, summary, content, source_url, publish_status, publish_at, author_id, create_time, update_time)
VALUES ('成都市教育考试院报考点（5143）2027 年报名公告', 'EXAM', NULL, '2027 年起研招网实行网上报名与网上确认一体化，报名照片用学信网 App 在线拍摄。', '成都市教育考试院报考点（代码 5143）发布 2027 年全国硕士研究生招生考试报名公告。

网上报名：2026 年 10 月 15 日至 24 日，每日 9:00—22:00；预报名：10 月 9 日至 12 日（10 月 9—10 日面向省内高校应届本科毕业生）。

两项流程变化：一是自 2027 年研考起实行网上报名与网上确认一体化，填报信息与报考志愿后可一并提交报考点要求的核验材料；二是报名照片直接使用学信网 App 在线拍摄上传，无需提前准备。

报名结束后由报考点集中审核，材料不符合要求会通过研招网反馈，考生按提示补充即可。

原文：中国研究生招生信息网网报公告（2026-10-08）。', 'https://yz.chsi.com.cn/sswbgg/pages/msgdetail.do?dwdm=5143&msg_id=606415', 'PUBLISHED', '2026-10-08 09:00:00', 1, NOW(), NOW());

-- 6. 2027 考研日历（已公布的写实日期，未公布的标「预估」）
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '咨询活动', '2027 研考招生宣传咨询活动', '2026-09-26', '2026-09-29', '研招网组织招生单位在线答疑，官方公告已结束，此处保留作为节点记录。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '预报名', '2027 研考网上预报名', '2026-10-09', '2026-10-12', '每日 9:00—22:00。10 月 9—10 日面向省内普通高校应届本科毕业生，10 月 11—12 日面向全省符合条件考生。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '正式报名', '2027 研考网上报名', '2026-10-15', '2026-10-24', '每日 9:00—22:00，逾期不补办；生成报名号后招生单位、报考点、考试方式不可修改。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '网上确认', '网上报名与网上确认一体化（四川）', '2026-10-15', '2026-10-24', '2027 年起研招网实行报名与确认一体化，报名期间一并提交核验材料，无需再单独确认。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '准考证', '准考证下载（预估）', '2026-12-10', NULL, '按往年惯例考前约 10 天开放下载，具体开放时间以研招网通知为准，本条为节奏预估。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '初试', '2027 研考初试', '2026-12-19', '2026-12-20', '12 月 19 日上午政治/管综、下午外国语；12 月 20 日上午业务课一、下午业务课二。教育部 2026-09-24 公告。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '成绩公布', '初试成绩公布（预估）', '2027-02-24', NULL, '按往年节奏预估在 2 月下旬，具体时间以各省教育考试院和招生单位公告为准。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '国家线', '国家线公布（预估）', '2027-03-12', NULL, '按往年节奏预估 3 月中旬，以教育部公布为准；2025 年国家线（工学）为 260 分。', NULL, 'PUBLISHED', NOW(), NOW());
INSERT INTO kaoyan_calendar (year, stage, title, start_date, end_date, content, notice_id, publish_status, create_time, update_time)
VALUES (2027, '复试调剂', '复试与调剂（预估）', '2027-03-20', '2027-04-30', '复试由招生单位自行组织，调剂系统一般 4 月开放，具体以研招网与院校通知为准。', NULL, 'PUBLISHED', NOW(), NOW());

-- 7. 让新院校马上能被关键词检索到：调用一次后台索引重建（见交付说明第 7 节验证命令）
