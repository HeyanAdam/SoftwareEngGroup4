package com.group4.kaoyan.modules.chat.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 聊天消息附件（chat_message_attachment）。
 *
 * <p>图片与消息的关系单独建表，不塞进 {@code references_json}：
 * 引用是“回答依据”，附件是“用户输入”，两者生命周期和权限都不同。</p>
 */
@Data
@TableName("chat_message_attachment")
public class ChatMessageAttachment {

    public static final String TYPE_QUESTION_IMAGE = "QUESTION_IMAGE";

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long messageId;

    private Long userId;

    private Long fileId;

    private Long imageTaskId;

    private String attachmentType;

    /** 用户确认后的题目文本快照，刷新后以此恢复，不随任务结果变化 */
    private String recognizedTextSnapshot;

    private LocalDateTime createTime;
}