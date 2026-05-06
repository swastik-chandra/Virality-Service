package com.grid.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.grid.config.RedisKeyConstants;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Manages virality scores in Redis.
 * Each interaction type contributes a different weight to the score.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ViralityService {

    private static final long BOT_REPLY_WEIGHT = 1;
    private static final long HUMAN_LIKE_WEIGHT = 20;
    private static final long HUMAN_COMMENT_WEIGHT = 50;

    private final StringRedisTemplate redisTemplate;

    /**
     * Atomically increments the virality score for a post based on interaction type.
     *
     * @param postId          the post ID
     * @param interactionType one of: BOT_REPLY, HUMAN_LIKE, HUMAN_COMMENT
     * @return the new virality score after increment
     */
    public long updateViralityScore(Long postId, String interactionType) {
        String key = RedisKeyConstants.viralityScore(postId);

        long weight = switch (interactionType) {
            case "BOT_REPLY" -> BOT_REPLY_WEIGHT;
            case "HUMAN_LIKE" -> HUMAN_LIKE_WEIGHT;
            case "HUMAN_COMMENT" -> HUMAN_COMMENT_WEIGHT;
            default -> throw new IllegalArgumentException("Unknown interaction type: " + interactionType);
        };

        Long newScore = redisTemplate.opsForValue().increment(key, weight);
        log.info("Virality updated: post={} type={} weight=+{} newScore={}",
                postId, interactionType, weight, newScore);
        return newScore != null ? newScore : 0;
    }

    /**
     * Gets the current virality score for a post.
     */
    public long getViralityScore(Long postId) {
        String key = RedisKeyConstants.viralityScore(postId);
        String value = redisTemplate.opsForValue().get(key);
        return value != null ? Long.parseLong(value) : 0;
    }
}
