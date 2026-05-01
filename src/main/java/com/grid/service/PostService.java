package com.grid.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.grid.dto.CreateCommentRequest;
import com.grid.dto.CreatePostRequest;
import com.grid.entity.Comment;
import com.grid.entity.Post;
import com.grid.exception.ResourceNotFoundException;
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
        // Verify post exists
        postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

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
        return saved;
    }

    public String likePost(Long postId) {
        // Verify post exists
        postRepository.findById(postId)
                .orElseThrow(() -> new ResourceNotFoundException("Post", postId));

        log.info("Post id={} liked (virality tracking in Phase 3)", postId);
        return "Post " + postId + " liked successfully";
    }
}
