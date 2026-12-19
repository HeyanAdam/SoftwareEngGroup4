package com.group4.kaoyan.modules.noticecalendar.service;

import com.group4.kaoyan.modules.noticecalendar.config.NoticeMqConfig;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticePublishMessage;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.StudentUserMapper;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationCommand;
import com.group4.kaoyan.modules.notification.service.NotificationCreationService;
import com.rabbitmq.client.Channel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * 通知发布广播消费者：给每个 STUDENT 生成一条站内通知。
 *
 * <p><b>幂等</b>：dedupKey = {@code NOTICE:{noticeId}:{userId}}，重复投递、重复消费都只会有一条；
 * 同一条消息里单个用户失败不影响其他人，下一次重投靠 dedupKey 跳过已创建的。
 * 通知落库后再由 {@link NotificationCreationService} 推送 WebSocket，离线用户刷新即可恢复。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NoticePublishConsumer {

    private final KaoyanNoticeMapper noticeMapper;
    private final StudentUserMapper studentUserMapper;
    private final NotificationCreationService notificationCreationService;

    @RabbitListener(queues = NoticeMqConfig.NOTICE_PUBLISH_QUEUE)
    public void consume(NoticePublishMessage payload, Message message, Channel channel) throws IOException {
        long deliveryTag = message.getMessageProperties().getDeliveryTag();
        if (payload == null || payload.noticeId() == null) {
            log.warn("通知广播消息缺少 noticeId，转死信 messageId={}",
                    message.getMessageProperties().getMessageId());
            channel.basicReject(deliveryTag, false);
            return;
        }
        KaoyanNotice notice = noticeMapper.selectById(payload.noticeId());
        if (notice == null || !"PUBLISHED".equals(notice.getPublishStatus())) {
            log.warn("通知不存在或未发布，跳过广播 noticeId={}", payload.noticeId());
            channel.basicAck(deliveryTag, false);
            return;
        }
        String content = org.springframework.util.StringUtils.hasText(notice.getSummary())
                ? notice.getSummary() : abbreviate(notice.getContent());
        int created = 0;
        int failed = 0;
        Exception firstFailure = null;
        try {
            for (Long userId : studentUserMapper.selectStudentUserIds()) {
                try {
                    CreateNotificationCommand command = new CreateNotificationCommand(
                            userId, "NOTICE", "INFO", notice.getTitle(), content,
                            "/notices?notice=" + notice.getId(),
                            "NOTICE:" + notice.getId() + ":" + userId);
                    if (notificationCreationService.createAndPush(command).created()) {
                        created++;
                    }
                } catch (Exception e) {
                    failed++;
                    if (firstFailure == null) {
                        firstFailure = e;
                    }
                    log.warn("生成通知失败 noticeId={} userId={}：{}", notice.getId(), userId, e.getMessage());
                }
            }
            if (failed > 0) {
                // 已创建的通知由 dedupKey 保底幂等；整条消息进入死信，人工重放时只补失败用户。
                throw new IllegalStateException("通知广播存在 " + failed + " 个失败用户", firstFailure);
            }
            channel.basicAck(deliveryTag, false);
            log.info("通知广播完成 noticeId={} 新增站内通知 {} 条", notice.getId(), created);
        } catch (Exception e) {
            log.error("通知广播失败并转入死信 noticeId={} messageId={}：{}",
                    notice.getId(), message.getMessageProperties().getMessageId(), e.getMessage(), e);
            channel.basicNack(deliveryTag, false, false);
        }
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 120 ? text : text.substring(0, 120) + "…";
    }
}
