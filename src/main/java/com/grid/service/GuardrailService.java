package com.grid.service;

import java.time.Duration;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.grid.config.RedisKeyConstants;
import com.grid.exception.TooManyRequestsException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Implements the three atomic guardrails for bot comments:
 *
 * 1. Horizontal Cap  — max 100 bot comments per post
 * 2. Vertical Cap    — max depth level of 20
 * 3. Cooldown Cap    — 10-minute cooldown per bot-human pair
 *
 * All Redis operations are atomic (INCR, SETNX) — no race conditions.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class GuardrailService {

    private static final long MAX_BOT_COMMENTS_PER_POST = 100;
    private static final int MAX_DEPTH_LEVEL = 20;
    private static final Duration COOLDOWN_TTL = Duration.ofSeconds(600); // 10 minutes

    private final StringRedisTemplate redisTemplate;

    /**
     * GUARDRAIL 1 — Horizontal Cap.
     * Atomically increments the bot comment count for a post.
     * If the count exceeds 100, rolls back the increment and rejects.
     *
     * Thread-safe: uses Redis INCR which is atomic.
     * Rollback: DECR on rejection ensures the counter stays accurate.
     */
    public void checkHorizontalCap(Long postId) {
        String key = RedisKeyConstants.botCount(postId);

        // Atomic increment — returns the new value AFTER increment
        Long currentCount = redisTemplate.opsForValue().increment(key);

        if (currentCount != null && currentCount > MAX_BOT_COMMENTS_PER_POST) {
            // Roll back: we incremented past the cap, so decrement to restore
            redisTemplate.opsForValue().decrement(key);
            log.warn("Horizontal cap exceeded: post={} botCount={} (max={})",
                    postId, currentCount, MAX_BOT_COMMENTS_PER_POST);
            throw new TooManyRequestsException(
                    "Bot comment limit reached for post " + postId
                    + ". Maximum " + MAX_BOT_COMMENTS_PER_POST + " bot comments allowed per post.");
        }

        log.debug("Horizontal cap check passed: post={} botCount={}", postId, currentCount);
    }

    /**
     * GUARDRAIL 2 — Vertical Cap.
     * Pure validation — no Redis call needed.
     * Rejects if depth level exceeds 20.
     */
    public void checkVerticalCap(Integer depthLevel) {
        if (depthLevel != null && depthLevel > MAX_DEPTH_LEVEL) {
            log.warn("Vertical cap exceeded: depthLevel={} (max={})", depthLevel, MAX_DEPTH_LEVEL);
            throw new TooManyRequestsException(
                    "Comment depth limit exceeded. Maximum depth is " + MAX_DEPTH_LEVEL
                    + ", but received " + depthLevel + ".");
        }

        log.debug("Vertical cap check passed: depthLevel={}", depthLevel);
    }

    /**
     * GUARDRAIL 3 — Cooldown Cap.
     * Uses SETNX (setIfAbsent) with TTL for atomic check-and-set.
     * If the key already exists, the bot is still in cooldown → reject.
     * If the key does not exist, it is created with a 10-minute TTL → allow.
     *
     * Thread-safe: setIfAbsent is atomic in Redis (SETNX + EXPIRE in one call).
     *
     * @param botId   the bot attempting to comment
     * @param humanId the human author of the post being commented on
     */
    public void checkCooldownCap(Long botId, Long humanId) {
        String key = RedisKeyConstants.cooldownKey(botId, humanId);

        // Atomic: SET key value EX ttl NX — sets only if key does not exist
        Boolean wasSet = redisTemplate.opsForValue().setIfAbsent(key, "1", COOLDOWN_TTL);

        if (Boolean.FALSE.equals(wasSet)) {
            log.warn("Cooldown cap triggered: bot={} human={} (TTL={}s)", botId, humanId, COOLDOWN_TTL.getSeconds());
            throw new TooManyRequestsException(
                    "Cooldown active: Bot " + botId + " must wait before replying to human " + humanId
                    + " again. Cooldown period: " + COOLDOWN_TTL.getSeconds() + " seconds.");
        }

        log.debug("Cooldown cap check passed: bot={} human={} (TTL set for {}s)",
                botId, humanId, COOLDOWN_TTL.getSeconds());
    }
}
