package com.assignment.socialapi.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;


@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${app.redis.notification-cooldown-ttl:900}")
    private long notifCooldownTtl;


    public void handleBotInteractionNotification(Long userId, String botName, String action) {
        String cooldownKey = RedisKeys.notifCooldown(userId);
        String message = "Bot " + botName + " " + action;


        Boolean firstNotif = redisTemplate.opsForValue()
            .setIfAbsent(cooldownKey, "1", Duration.ofSeconds(notifCooldownTtl));

        if (Boolean.TRUE.equals(firstNotif)) {

            log.info("📲 Push Notification Sent to User {}: \"{}\"", userId, message);
        } else {

            String listKey = RedisKeys.pendingNotifs(userId);
            redisTemplate.opsForList().leftPush(listKey, message);
            log.debug("📥 Queued notification for user {}: \"{}\"", userId, message);
        }
    }
}
