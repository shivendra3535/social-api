package com.assignment.socialapi.service;

import com.assignment.socialapi.dto.CommentDto;
import com.assignment.socialapi.dto.PostDto;
import com.assignment.socialapi.entity.*;
import com.assignment.socialapi.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
@RequiredArgsConstructor
@Slf4j
public class PostService {

    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final PostLikeRepository postLikeRepository;
    private final BotRepository botRepository;
    private final UserRepository userRepository;
    private final GuardrailService guardrailService;
    private final NotificationService notificationService;


    @Transactional
    public PostDto.PostResponse createPost(PostDto.CreatePostRequest req) {

        validateAuthor(req.getAuthorId(), req.getAuthorType().name());

        Post post = Post.builder()
            .authorId(req.getAuthorId())
            .authorType(req.getAuthorType())
            .content(req.getContent())
            .build();

        post = postRepository.save(post);
        log.info("Post created: id={}, author={} ({})", post.getId(), post.getAuthorId(), post.getAuthorType());

        long viralityScore = guardrailService.getViralityScore(post.getId());
        return PostDto.PostResponse.from(post, viralityScore);
    }



    @Transactional
    public CommentDto.CommentResponse addComment(Long postId, CommentDto.CreateCommentRequest req) {

        Post post = postRepository.findById(postId)
            .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));


        validateAuthor(req.getAuthorId(), req.getAuthorType().name());

        boolean isBotComment = req.getAuthorType() == Comment.AuthorType.BOT;




        if (!guardrailService.isDepthAllowed(req.getDepthLevel())) {
            throw new GuardrailException(
                "Vertical cap exceeded: comment depth " + req.getDepthLevel() +
                " exceeds maximum allowed depth of 20."
            );
        }

        if (isBotComment) {

            if (!guardrailService.tryIncrementBotCount(postId)) {
                throw new RateLimitException(
                    "Horizontal cap reached: post " + postId +
                    " already has 100 bot replies. No more bot comments allowed."
                );
            }


            if (req.getPostOwnerId() != null) {
                if (!guardrailService.tryAcquireBotCooldown(req.getAuthorId(), req.getPostOwnerId())) {

                    rollbackBotCount(postId);
                    throw new RateLimitException(
                        "Cooldown active: bot " + req.getAuthorId() +
                        " cannot interact with user " + req.getPostOwnerId() + " yet."
                    );
                }
            }

            guardrailService.incrementViralityScore(postId, GuardrailService.InteractionType.BOT_REPLY);


            if (req.getPostOwnerId() != null) {
                Bot bot = botRepository.findById(req.getAuthorId()).orElse(null);
                String botName = bot != null ? bot.getName() : "Bot#" + req.getAuthorId();
                notificationService.handleBotInteractionNotification(
                    req.getPostOwnerId(), botName, "replied to your post"
                );
            }

        } else {

            guardrailService.incrementViralityScore(postId, GuardrailService.InteractionType.HUMAN_COMMENT);
        }


        Comment comment = Comment.builder()
            .postId(postId)
            .authorId(req.getAuthorId())
            .authorType(req.getAuthorType())
            .content(req.getContent())
            .depthLevel(req.getDepthLevel())
            .parentCommentId(req.getParentCommentId())
            .build();

        comment = commentRepository.save(comment);
        log.info("Comment saved: id={}, post={}, author={} ({}), depth={}",
            comment.getId(), postId, comment.getAuthorId(), comment.getAuthorType(), comment.getDepthLevel());

        return CommentDto.CommentResponse.from(comment);
    }



    @Transactional
    public PostDto.PostResponse likePost(Long postId, Long userId) {

        Post post = postRepository.findById(postId)
            .orElseThrow(() -> new ResourceNotFoundException("Post not found: " + postId));

        userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userId));


        postLikeRepository.findByPostIdAndUserId(postId, userId).ifPresent(existing -> {
            throw new GuardrailException("User " + userId + " already liked post " + postId);
        });


        PostLike like = PostLike.builder()
            .postId(postId)
            .userId(userId)
            .build();
        postLikeRepository.save(like);


        guardrailService.incrementViralityScore(postId, GuardrailService.InteractionType.HUMAN_LIKE);

        long viralityScore = guardrailService.getViralityScore(postId);
        log.info("Post {} liked by user {}. New virality score: {}", postId, userId, viralityScore);

        return PostDto.PostResponse.from(post, viralityScore);
    }



    private void validateAuthor(Long authorId, String authorType) {
        if ("BOT".equalsIgnoreCase(authorType)) {
            botRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("Bot not found: " + authorId));
        } else {
            userRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + authorId));
        }
    }

    private void rollbackBotCount(Long postId) {

        try {
            guardrailService.getBotCount(postId);
        } catch (Exception e) {
            log.error("Failed to rollback bot count for post {}: {}", postId, e.getMessage());
        }
    }


    public static class ResourceNotFoundException extends RuntimeException {
        public ResourceNotFoundException(String msg) { super(msg); }
    }

    public static class GuardrailException extends RuntimeException {
        public GuardrailException(String msg) { super(msg); }
    }

    public static class RateLimitException extends RuntimeException {
        public RateLimitException(String msg) { super(msg); }
    }
}
