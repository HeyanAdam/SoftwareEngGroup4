package com.group4.kaoyan.modules.today.mapper;

import com.group4.kaoyan.modules.today.entity.RecentChatRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 今日页「最近答疑」只读查询。
 *
 * <p>只读：会话与消息的写入仍由 {@code ChatService} 负责，今日页只取最后一条会话
 * 与其最后一条消息的正文，用于渲染 {@code lastMessagePreview}（≤50 字）。</p>
 */
@Mapper
public interface TodayChatMapper {

    @Select("SELECT c.id AS conversationId,"
            + " (SELECT m.content FROM chat_message m WHERE m.conversation_id = c.id"
            + "  ORDER BY m.id DESC LIMIT 1) AS lastMessagePreview,"
            + " c.update_time AS updatedAt"
            + " FROM chat_conversation c"
            + " WHERE c.user_id = #{userId} AND c.deleted = 0"
            + " ORDER BY c.update_time DESC, c.id DESC LIMIT 1")
    RecentChatRow selectLatestConversation(@Param("userId") Long userId);
}