package com.group4.kaoyan.modules.noticecalendar.service;

import com.group4.kaoyan.modules.noticecalendar.dto.NoticePublishMessage;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.StudentUserMapper;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationCommand;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationResult;
import com.group4.kaoyan.modules.notification.service.NotificationCreationService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class NoticePublishConsumerTest {

    private KaoyanNoticeMapper noticeMapper;
    private StudentUserMapper studentMapper;
    private NotificationCreationService notificationService;
    private Channel channel;
    private NoticePublishConsumer consumer;

    @BeforeEach
    void setUp() {
        noticeMapper = mock(KaoyanNoticeMapper.class);
        studentMapper = mock(StudentUserMapper.class);
        notificationService = mock(NotificationCreationService.class);
        channel = mock(Channel.class);
        consumer = new NoticePublishConsumer(noticeMapper, studentMapper, notificationService);
    }

    @Test
    void successfulBroadcastAcksTheOriginalManualAckMessage() throws Exception {
        KaoyanNotice notice = new KaoyanNotice();
        notice.setId(9L);
        notice.setTitle("通知");
        notice.setSummary("摘要");
        notice.setPublishStatus("PUBLISHED");
        when(noticeMapper.selectById(9L)).thenReturn(notice);
        when(studentMapper.selectStudentUserIds()).thenReturn(List.of(11L, 12L));
        when(notificationService.createAndPush(any()))
                .thenReturn(new CreateNotificationResult(true, null, 1));

        consumer.consume(new NoticePublishMessage(9L, null, null, null), message(), channel);

        verify(channel).basicAck(77L, false);
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        ArgumentCaptor<CreateNotificationCommand> captor =
                ArgumentCaptor.forClass(CreateNotificationCommand.class);
        verify(notificationService, times(2)).createAndPush(captor.capture());
        assertEquals("NOTICE:9:11", captor.getAllValues().get(0).dedupKey());
    }

    @Test
    void partialBroadcastFailureRejectsToDeadLetter() throws Exception {
        KaoyanNotice notice = new KaoyanNotice();
        notice.setId(9L);
        notice.setTitle("通知");
        notice.setPublishStatus("PUBLISHED");
        when(noticeMapper.selectById(9L)).thenReturn(notice);
        when(studentMapper.selectStudentUserIds()).thenReturn(List.of(11L, 12L));
        when(notificationService.createAndPush(any()))
                .thenReturn(new CreateNotificationResult(true, null, 1))
                .thenThrow(new IllegalStateException("database busy"));

        consumer.consume(new NoticePublishMessage(9L, null, null, null), message(), channel);

        verify(channel).basicNack(77L, false, false);
        verify(channel, never()).basicAck(anyLong(), anyBoolean());
    }

    private static Message message() {
        MessageProperties properties = new MessageProperties();
        properties.setDeliveryTag(77L);
        properties.setMessageId("notice-9");
        return new Message(new byte[0], properties);
    }
}
