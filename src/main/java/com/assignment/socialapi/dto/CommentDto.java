package com.assignment.socialapi.dto;

import com.assignment.socialapi.entity.Comment;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

public class CommentDto {

    @Data
    public static class CreateCommentRequest {
        @NotNull(message = "authorId is required")
        private Long authorId;

        @NotNull(message = "authorType is required (USER or BOT)")
        private Comment.AuthorType authorType;

        @NotBlank(message = "content cannot be blank")
        private String content;


        @Min(value = 0, message = "depthLevel must be >= 0")
        private int depthLevel = 0;

        private Long parentCommentId;

        private Long postOwnerId;
    }

    @Data
    public static class CommentResponse {
        private Long id;
        private Long postId;
        private Long authorId;
        private Comment.AuthorType authorType;
        private String content;
        private int depthLevel;
        private Long parentCommentId;
        private String createdAt;

        public static CommentResponse from(Comment c) {
            CommentResponse r = new CommentResponse();
            r.id = c.getId();
            r.postId = c.getPostId();
            r.authorId = c.getAuthorId();
            r.authorType = c.getAuthorType();
            r.content = c.getContent();
            r.depthLevel = c.getDepthLevel();
            r.parentCommentId = c.getParentCommentId();
            r.createdAt = c.getCreatedAt() != null ? c.getCreatedAt().toString() : null;
            return r;
        }
    }
}
