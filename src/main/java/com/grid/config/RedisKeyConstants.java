package com.grid.config;

/**
 * Central registry for all Redis key patterns.
 * All keys are namespaced to avoid collisions.
 */
public final class RedisKeyConstants {

    private RedisKeyConstants() {
        // Utility class — no instantiation
    }

    /** Virality score for a post. Value: integer score. */
    public static String viralityScore(Long postId) {
        return "post:" + postId + ":virality_score";
    }

    /** Horizontal cap: total bot comment count on a post. Value: integer count. */
    public static String botCount(Long postId) {
        return "post:" + postId + ":bot_count";
    }

    /** Cooldown cap: prevents same bot from replying to same human too frequently. TTL-based. */
    public static String cooldownKey(Long botId, Long humanId) {
        return "cooldown:bot_" + botId + ":human_" + humanId;
    }

    /** Per-user notification cooldown. TTL-based. */
    public static String notifCooldown(Long userId) {
        return "user:" + userId + ":notif_cooldown";
    }

    /** Pending notification count for a user. Value: integer count. */
    public static String pendingNotifs(Long userId) {
        return "user:" + userId + ":pending_notifs";
    }
}
