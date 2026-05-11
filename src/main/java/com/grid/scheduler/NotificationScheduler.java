package com.grid.scheduler;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.grid.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * CRON sweeper that runs every 5 minutes to drain and summarize
 * batched notifications from Redis pending lists.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationScheduler {

    private final NotificationService notificationService;

    /**
     * Runs every 5 minutes (300000 ms).
     * For quick testing, change fixedRate to 5000 (5 seconds).
     */
    @Scheduled(fixedRate = 300000)
    public void sweepNotifications() {
        log.info("CRON: Notification sweep started.");
        int count = notificationService.sweepPendingNotifications();
        log.info("CRON: Notification sweep completed. Users notified: {}", count);
    }
}
