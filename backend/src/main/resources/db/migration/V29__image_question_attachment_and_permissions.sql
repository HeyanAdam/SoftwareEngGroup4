-- 拍照搜题：聊天消息与题目图片的关联表
-- 说明：图片与消息的关系不塞进 chat_message.references_json，
-- 独立建表才能保证「同一消息 + 同一文件」只关联一次，且识别快照可独立留存。

CREATE TABLE IF NOT EXISTS chat_message_attachment (
  id BIGINT NOT NULL AUTO_INCREMENT,
  message_id BIGINT NOT NULL COMMENT 'chat_message.id',
  user_id BIGINT NOT NULL,
  file_id BIGINT NOT NULL COMMENT 'file_object.id，场景 QUESTION_IMAGE',
  image_task_id BIGINT NOT NULL COMMENT 'sys_async_task.id，task_type=IMAGE_QUESTION',
  attachment_type VARCHAR(32) NOT NULL DEFAULT 'QUESTION_IMAGE',
  recognized_text_snapshot LONGTEXT NULL COMMENT '用户确认后的题目文本快照',
  create_time DATETIME NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_chat_attachment_message_file (message_id, file_id),
  KEY idx_chat_attachment_user (user_id),
  KEY idx_chat_attachment_task (image_task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息附件（拍照搜题图片）';

-- 拍照搜题使用既有 file:upload 权限上传题目图片；
-- 这里只补充「学生角色已有 file:upload」的兜底绑定，避免历史库里被误删后无法上传。
INSERT INTO sys_role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM sys_role r
JOIN sys_permission p ON p.perm_code = 'file:upload'
WHERE r.role_code = 'STUDENT'
  AND NOT EXISTS (
    SELECT 1 FROM sys_role_permission rp
    WHERE rp.role_id = r.id AND rp.permission_id = p.id
  );