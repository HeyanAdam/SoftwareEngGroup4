package com.group4.kaoyan.modules.chat.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.group4.kaoyan.modules.chat.entity.ChatMessageAttachment;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ChatAttachmentMapper extends BaseMapper<ChatMessageAttachment> {
}