-- ============================================================================
-- AI 数字人模块 · 迁移 V27
-- 内容：用户数字人设置表（一人一条）、每日学习打卡表（一天一条，唯一约束防重复）
-- 契约：《AI数字人_成员A_后端与交互能力操作文档》第 5.1、5.2 节
--       模式枚举固定为大写 SCHOLAR/GENTLE/STRICT，默认 GENTLE
--       打卡当天已算出的连续天数随记录落库（current_streak_days）
-- ============================================================================

CREATE TABLE IF NOT EXISTS `user_persona_setting` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `persona_mode` VARCHAR(16) NOT NULL DEFAULT 'GENTLE' COMMENT 'SCHOLAR/GENTLE/STRICT',
  `voice_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用语音',
  `auto_read` TINYINT NOT NULL DEFAULT 1 COMMENT '是否自动朗读回答',
  `auto_move_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '是否允许桌宠自动巡游',
  `speech_rate` DECIMAL(3,2) NOT NULL DEFAULT 0.95 COMMENT '语速',
  `avatar_style` VARCHAR(16) NOT NULL DEFAULT 'DEFAULT' COMMENT '数字人样式',
  `create_time` DATETIME NOT NULL,
  `update_time` DATETIME NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_persona_setting_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户数字人设置';

CREATE TABLE IF NOT EXISTS `study_checkin` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `checkin_date` DATE NOT NULL COMMENT '打卡日期',
  `study_minutes` INT NOT NULL DEFAULT 0 COMMENT '当日学习分钟数',
  `mood` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'GREAT/GOOD/NORMAL/LOW',
  `note` VARCHAR(200) NULL COMMENT '打卡备注',
  `current_streak_days` INT NOT NULL DEFAULT 1 COMMENT '打卡当天的连续天数',
  `create_time` DATETIME NOT NULL,
  `update_time` DATETIME NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_checkin_user_date` (`user_id`, `checkin_date`),
  KEY `idx_checkin_user_date` (`user_id`, `checkin_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日学习打卡';