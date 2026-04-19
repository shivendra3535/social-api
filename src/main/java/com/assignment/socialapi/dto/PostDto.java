package com.assignment.socialapi.dto;

import com.assignment.socialapi.entity.Post;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

public class PostDto {

    @Data
    public static class CreatePostRequest {
        @NotNull(message = "authorId is required")
        private Long authorId;

        @NotNull(message = "authorType is required (USER or BOT)")
        private Post.AuthorType authorType;

        @NotBlank(message = "content cannot be blank")
        private String content;
    }

    @Data
    public static class PostResponse {
        private Long id;
        private Long authorId;
        private Post.AuthorType authorType;
        private String content;
        private String createdAt;
        private long viralityScore;

        public static PostResponse from(Post post, long viralityScore) {
            PostResponse r = new PostResponse();
            r.id = post.getId();
            r.authorId = post.getAuthorId();
            r.authorType = post.getAuthorType();
            r.content = post.getContent();
            r.createdAt = post.getCreatedAt() != null ? post.getCreatedAt().toString() : null;
            r.viralityScore = viralityScore;
            return r;
        }
    }
}
