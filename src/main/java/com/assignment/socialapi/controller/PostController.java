package com.assignment.socialapi.controller;

import com.assignment.socialapi.dto.ApiResponse;
import com.assignment.socialapi.dto.CommentDto;
import com.assignment.socialapi.dto.PostDto;
import com.assignment.socialapi.service.PostService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/posts")
@RequiredArgsConstructor
@Slf4j
public class PostController {

    private final PostService postService;


    @PostMapping
    public ResponseEntity<ApiResponse<PostDto.PostResponse>> createPost(
            @Valid @RequestBody PostDto.CreatePostRequest request) {

        PostDto.PostResponse response = postService.createPost(request);
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Post created successfully", response));
    }


    @PostMapping("/{postId}/comments")
    public ResponseEntity<ApiResponse<CommentDto.CommentResponse>> addComment(
            @PathVariable Long postId,
            @Valid @RequestBody CommentDto.CreateCommentRequest request) {

        CommentDto.CommentResponse response = postService.addComment(postId, request);
        return ResponseEntity
            .status(HttpStatus.CREATED)
            .body(ApiResponse.ok("Comment added successfully", response));
    }


    @PostMapping("/{postId}/like")
    public ResponseEntity<ApiResponse<PostDto.PostResponse>> likePost(
            @PathVariable Long postId,
            @RequestParam Long userId) {

        PostDto.PostResponse response = postService.likePost(postId, userId);
        return ResponseEntity.ok(ApiResponse.ok("Post liked successfully", response));
    }
}
