-- ============================================================================
-- AI 伴学数字人 · 成员 A · 迁移 V27
-- 内容：数字人配置表（一人一条）、每日打卡表（一天一条，唯一约束防重复）
-- 说明：不改动任何既有业务表结构
--       模式枚举沿用《4组 数据库设计文档》表5-1：scholar/gentle/strict
--       连续打卡天数由服务端实时计算，不落库（同 StudyTask 不存 OVERDUE 的约定）
-- ============================================================================

CREATE TABLE IF NOT EXISTS `persona_setting` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `persona_mode` VARCHAR(20) NOT NULL DEFAULT 'scholar' COMMENT 'scholar学霸 gentle温和 strict严格',
  `avatar_key` VARCHAR(64) NOT NULL DEFAULT 'avatar_01' COMMENT '数字人形象标识',
  `voice_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '1开启语音朗读 0关闭',
  `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_persona_setting_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人配置';

CREATE TABLE IF NOT EXISTS `persona_checkin` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `checkin_date` DATE NOT NULL COMMENT '打卡日期，由后端按 Asia/Shanghai 传入',
  `study_duration` INT NOT NULL DEFAULT 0 COMMENT '当日学习时长（分钟）',
  `checkin_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '打卡时刻',
  UNIQUE KEY `uk_persona_checkin_user_date` (`user_id`, `checkin_date`),
  KEY `idx_persona_checkin_user_time` (`user_id`, `checkin_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数字人每日打卡';