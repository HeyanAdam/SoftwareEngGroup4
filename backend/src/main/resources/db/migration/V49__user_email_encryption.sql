-- V49: 数据库敏感数据加密配套（安全策略第 2 条）
--
-- 号段说明：本迁移原为 V48，rebase 到最新 main 时与丙的 V48__mock_exam.sql
--          （PR #109 已合入）撞号。main 的号已生效且可能已有人执行，按"后合入者让号"
--          的惯例改到 V49；两个文件内容没有任何关联，只是版本号相邻。
--          若你本地库此前已执行过旧编号的 V48（description = user email encryption），
--          需要把 flyway_schema_history 里那一条的 version 改成 49、script 改成
--          V49__user_email_encryption.sql，否则会报 resolved migration not applied
--          或重复加列。
--
-- 背景：sys_user.email 之前是明文。改成本项目自研的 AES-256-GCM 字段加密后，
-- 同一个邮箱每次加密的密文都不同（IV 随机），数据库无法再用 `where email = ?` 查询，
-- 登录（邮箱验证码）、注册查重、找回密码都会失效。
--
-- 方案：增加 email_hash 盲索引列，值 = HMAC-SHA256(小写去空格邮箱, 应用侧密钥)。
-- 查询时先算摘要再等值匹配，既保住查询能力，又不会让攻击者拿库后靠彩虹表反推邮箱。
--
-- 注意：
-- 1. 存量数据不在这里洗——SQL 里没有应用侧密钥，算不出真正的 AES-GCM 密文。
--    由应用启动时的 EmailEncryptionBackfill 逐条加密回填，幂等可重跑。
-- 2. 不加唯一索引：老数据里可能本来就有重复邮箱，加唯一会直接让迁移失败，
--    业务侧仍由 countByEmail 拦重复。
ALTER TABLE `sys_user`
    ADD COLUMN `email_hash` CHAR(64) NULL COMMENT '邮箱盲索引：HMAC-SHA256(小写邮箱)，用于加密后等值查询',
    ADD KEY `idx_sys_user_email_hash` (`email_hash`);

-- 3. 登录日志里的历史明文邮箱就地脱敏（新写入的由 LoginLogService 直接写脱敏值）。
--    登录日志只需要"看得出是哪个账号"，不需要还原，所以用脱敏而不是加密。
--    NOT LIKE '%***%' 保证幂等：已经脱敏过的行不会被重复处理。
UPDATE `sys_login_log`
SET `account` = CONCAT(LEFT(`account`, 1), '***', SUBSTRING(`account`, LOCATE('@', `account`)))
WHERE `account` LIKE '%@%'
  AND `account` NOT LIKE '%***%';
