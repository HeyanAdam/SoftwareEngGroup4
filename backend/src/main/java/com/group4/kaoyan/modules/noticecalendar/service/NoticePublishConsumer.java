package com.group4.kaoyan.modules.noticecalendar.service;

import com.group4.kaoyan.modules.noticecalendar.config.NoticeMqConfig;
import com.group4.kaoyan.modules.noticecalendar.dto.NoticePublishMessage;
import com.group4.kaoyan.modules.noticecalendar.entity.KaoyanNotice;
import com.group4.kaoyan.modules.noticecalendar.mapper.KaoyanNoticeMapper;
import com.group4.kaoyan.modules.noticecalendar.mapper.StudentUserMapper;
import com.group4.kaoyan.modules.notification.dto.CreateNotificationCommand;
import com.group4.kaoyan.modules.notification.service.NotificationCreationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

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
    public void consume(NoticePublishMessage message) {
        if (message == null || message.noticeId() == null) {
            log.warn("通知广播消息缺少 noticeId，直接丢弃");
            return;
        }
        KaoyanNotice notice = noticeMapper.selectById(message.noticeId());
        if (notice == null || !"PUBLISHED".equals(notice.getPublishStatus())) {
            log.warn("通知不存在或未发布，跳过广播 noticeId={}", message.noticeId());
            return;
        }
        String content = org.springframework.util.StringUtils.hasText(notice.getSummary())
                ? notice.getSummary() : abbreviate(notice.getContent());
        int created = 0;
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
                log.warn("生成通知失败 noticeId={} userId={}：{}", notice.getId(), userId, e.getMessage());
            }
        }
        log.info("通知广播完成 noticeId={} 新增站内通知 {} 条", notice.getId(), created);
    }

    private static String abbreviate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= 120 ? text : text.substring(0, 120) + "…";
    }
}
