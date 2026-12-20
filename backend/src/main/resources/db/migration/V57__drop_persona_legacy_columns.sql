-- ============================================================================
-- AI 数字人模块 · 迁移 V57
-- 【精读】所属任务：AI 数字人（下线清理）。
-- 【精读】删除 Live2D / 自动巡游时期遗留的两列 auto_move_enabled、avatar_style；
--         对应 Java 侧 PersonaSettingsDTO/VO、UserPersonaSetting、PersonaSettingMapper.xml 已同步移除字段。
-- 【精读】注意：V27/V28 是已应用脚本，保持原样不改（改了会触发 Flyway 校验和不一致），结构变更一律追加新迁移。
-- ============================================================================

ALTER TABLE `user_persona_setting`
  DROP COLUMN `auto_move_enabled`,
  DROP COLUMN `avatar_style`;
