package com.assignment.socialapi.controller;

import com.assignment.socialapi.dto.ApiResponse;
import com.assignment.socialapi.entity.Bot;
import com.assignment.socialapi.entity.User;
import com.assignment.socialapi.repository.BotRepository;
import com.assignment.socialapi.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;


@RestController
@RequestMapping("/api/seed")
@RequiredArgsConstructor
public class SeedController {

    private final UserRepository userRepository;
    private final BotRepository botRepository;

    @PostMapping("/users")
    public ResponseEntity<ApiResponse<User>> createUser(@RequestBody Map<String, Object> body) {
        User user = User.builder()
            .username((String) body.get("username"))
            .isPremium(Boolean.TRUE.equals(body.get("isPremium")))
            .build();
        user = userRepository.save(user);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("User created", user));
    }

    @PostMapping("/bots")
    public ResponseEntity<ApiResponse<Bot>> createBot(@RequestBody Map<String, Object> body) {
        Bot bot = Bot.builder()
            .name((String) body.get("name"))
            .personaDescription((String) body.get("personaDescription"))
            .build();
        bot = botRepository.save(bot);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Bot created", bot));
    }
}
