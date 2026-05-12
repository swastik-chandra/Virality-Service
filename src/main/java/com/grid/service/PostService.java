package com.grid.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.grid.dto.CreateCommentRequest;
import com.grid.dto.CreatePostRequest;
import com.grid.entity.Bot;
import com.grid.entity.Comment;
import com.grid.entity.Post;
import com.grid.exception.ResourceNotFoundException;
import com.grid.repository.BotRepository;
import com.grid.repository.CommentRepository;
import com.grid.repository.PostRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final BotRepository botRepository;
    private final ViralityService viralityService;
    private final GuardrailService guardrailService;
    private final NotificationService notificationService;

    @Transactional
    public Post createPost(CreatePostRequest request) {
        Post post = Post.builder()
                .content(request.getContent())
                .authorId(request.getAuthorId())
                .authorIsBot(request.getAuthorIsBot())
                .createdAt(LocalDateTime.now())
                .build();

        Post saved = postRepository.save(post);
        log.info("Created post id={} by author={} (bot={})",
                saved.getId(), saved.getAuthorId(), saved.getAuthorIsBot());
        return saved;
    }

    @Transactional
    public Comment addComment(Long postId, CreateCommentRequest request) {
        // 1. Verify post exists
        Post post = postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        // 2. If bot comment, run all 3 guardrail checks BEFORE saving
        if (Boolean.TRUE.equals(request.getAuthorIsBot())) {
            log.info("Bot comment attempt: bot={} on post={} depth={}",
                    request.getAuthorId(), postId, request.getDepthLevel());

            // Guardrail 2: Vertical Cap — check first (cheapest, no Redis call)
            guardrailService.checkVerticalCap(request.getDepthLevel());

            // Guardrail 3: Cooldown Cap — atomic SETNX with TTL
            guardrailService.checkCooldownCap(request.getAuthorId(), post.getAuthorId());

            // Guardrail 1: Horizontal Cap — atomic INCR with rollback
            guardrailService.checkHorizontalCap(postId);
        }

        // 3. All checks passed — save to Postgres
        Comment comment = Comment.builder()
                .postId(postId)
                .authorId(request.getAuthorId())
                .authorIsBot(request.getAuthorIsBot())
                .content(request.getContent())
                .depthLevel(request.getDepthLevel())
                .createdAt(LocalDateTime.now())
                .build();

        Comment saved = commentRepository.save(comment);
        log.info("Added comment id={} on post={} by author={} (bot={}, depth={})",
                saved.getId(), postId, saved.getAuthorId(),
                saved.getAuthorIsBot(), saved.getDepthLevel());

        // 4. Update virality score
        if (Boolean.TRUE.equals(request.getAuthorIsBot())) {
            viralityService.updateViralityScore(postId, "BOT_REPLY");

            // 5. Notify the post owner (only if the post author is a human)
            if (Boolean.FALSE.equals(post.getAuthorIsBot())) {
                String botName = botRepository.findById(request.getAuthorId())
                        .map(Bot::getName)
                        .orElse("Bot " + request.getAuthorId());
                String message = "Bot " + botName + " replied to your post";
                notificationService.notifyUser(post.getAuthorId(), request.getAuthorId(), message);
            }
        } else {
            viralityService.updateViralityScore(postId, "HUMAN_COMMENT");
        }

        return saved;
    }

    public String likePost(Long postId) {
        // Verify post exists
        postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        // Update virality score
        long newScore = viralityService.updateViralityScore(postId, "HUMAN_LIKE");
        log.info("Post id={} liked. New virality score: {}", postId, newScore);
        return "Post " + postId + " liked successfully. Virality score: " + newScore;
    }
}
