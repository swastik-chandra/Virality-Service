package com.grid.service;

import java.time.Duration;
import java.util.Set;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.grid.config.RedisKeyConstants;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Notification throttler.
 *
 * - First notification to a user within 15 minutes: send immediately (logged).
 * - Subsequent notifications within the cooldown: batched into a Redis list.
 * - The CRON sweeper (NotificationScheduler) drains the pending list periodically.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private static final Duration NOTIF_COOLDOWN_TTL = Duration.ofSeconds(900); // 15 minutes

    private final StringRedisTemplate redisTemplate;

    /**
     * Notify a user about a bot interaction.
     *
     * @param userId  the human user to notify
     * @param botId   the bot that triggered the notification
     * @param message the notification message (e.g., "Bot BotAlpha replied to your post")
     */
    public void notifyUser(Long userId, Long botId, String message) {
        String cooldownKey = RedisKeyConstants.notifCooldown(userId);
        String pendingKey = RedisKeyConstants.pendingNotifs(userId);

        // Check if user was already notified within the cooldown window
        Boolean cooldownExists = redisTemplate.hasKey(cooldownKey);

        if (Boolean.TRUE.equals(cooldownExists)) {
            // Cooldown active — batch this notification into the pending list
            redisTemplate.opsForList().rightPush(pendingKey, message);
            log.info("Notification batched for user {}: \"{}\" (cooldown active, pending count: {})",
                    userId, message, redisTemplate.opsForList().size(pendingKey));
        } else {
            // No cooldown — send immediately and start the cooldown
            log.info("Push Notification Sent to User {}: {}", userId, message);

            // Set cooldown TTL to prevent immediate re-notification
            redisTemplate.opsForValue().set(cooldownKey, "1", NOTIF_COOLDOWN_TTL);
        }
    }

    /**
     * Scans for all pending notification lists, summarizes, and drains them.
     * Called by NotificationScheduler on a fixed interval.
     *
     * @return number of users that received summarized notifications
     */
    public int sweepPendingNotifications() {
        Set<String> pendingKeys = redisTemplate.keys("user:*:pending_notifs");

        if (pendingKeys == null || pendingKeys.isEmpty()) {
            log.info("CRON: No pending notifications.");
            return 0;
        }

        int usersNotified = 0;

        for (String key : pendingKeys) {
            Long count = redisTemplate.opsForList().size(key);
            if (count == null || count == 0) {
                continue;
            }

            // Pop the first message to extract the bot name
            String firstMessage = redisTemplate.opsForList().leftPop(key);

            // Delete the rest of the list
            redisTemplate.delete(key);

            // Build summarized notification
            if (count == 1) {
                log.info("Summarized Push Notification: {}", firstMessage);
            } else {
                // Extract bot name from first message (format: "Bot XYZ replied to your post")
                String botName = extractBotName(firstMessage);
                log.info("Summarized Push Notification: {} and {} others interacted with your posts.",
                        botName, count - 1);
            }

            usersNotified++;
        }

        log.info("CRON: Swept pending notifications for {} user(s).", usersNotified);
        return usersNotified;
    }

    /**
     * Extracts bot name from notification message format: "Bot {name} replied to your post"
     */
    private String extractBotName(String message) {
        if (message != null && message.startsWith("Bot ")) {
            int endIndex = message.indexOf(" replied");
            if (endIndex > 4) {
                return message.substring(4, endIndex);
            }
        }
        return "A bot";
    }
}
