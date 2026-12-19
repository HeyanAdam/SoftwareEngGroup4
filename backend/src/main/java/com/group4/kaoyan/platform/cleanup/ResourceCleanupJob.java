package com.group4.kaoyan.platform.cleanup;

import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Profile("!test")
@ConditionalOnProperty(name = "kaoyan.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class ResourceCleanupJob {

    private final ResourceCleanupService cleanupService;

    @Scheduled(fixedDelayString = "${kaoyan.cleanup.poll-delay-ms:15000}")
    @SchedulerLock(name = "resource-cleanup-outbox", lockAtMostFor = "PT2M")
    public void process() {
        cleanupService.processDue();
    }
}
