package com.group4.kaoyan.platform.messaging;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.group4.kaoyan.common.R;
import com.group4.kaoyan.common.security.PermissionConstants;
import com.group4.kaoyan.modules.audit.annotation.AuditLog;
import com.group4.kaoyan.platform.dashboard.service.RabbitQueueMetricsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/mq")
@RequiredArgsConstructor
public class AdminMqController {

    private final RabbitQueueMetricsService metricsService;
    private final DeadLetterReplayService replayService;

    /** 五队列实时快照，供大屏和运维页共用。 */
    @SaCheckPermission(PermissionConstants.ADMIN_USER_LIST)
    @GetMapping("/queues")
    public R<RabbitQueueMetricsService.QueueMetrics> queues() {
        return R.ok(metricsService.probe());
    }

    /** 将指定 DLQ 队首最多 limit 条消息重放到对应主队列。 */
    @SaCheckPermission(PermissionConstants.MQ_MANAGE)
    @PostMapping("/dlq/{queueKey}/replay")
    @AuditLog(module = "mq", action = "REPLAY_DLQ", resourceType = "QUEUE")
    public R<DeadLetterReplayService.ReplayResult> replay(
            @PathVariable String queueKey,
            @Valid @RequestBody(required = false) DlqReplayRequest request) {
        Integer limit = request == null ? null : request.limit();
        return R.ok(replayService.replay(queueKey, limit));
    }
}
