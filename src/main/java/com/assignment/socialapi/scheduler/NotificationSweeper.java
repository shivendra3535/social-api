package com.assignment.socialapi.scheduler;

import com.assignment.socialapi.service.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;


@Component
@RequiredArgsConstructor
@Slf4j
public class NotificationSweeper {

    private final RedisTemplate<String, String> redisTemplate;


    @Scheduled(cron = "0 */5 * * * *")
    public void sweepPendingNotifications() {
        log.info("🔄 [CRON] Notification sweeper started...");


        Set<String> keys = redisTemplate.keys(RedisKeys.pendingNotifsPattern());

        if (keys == null || keys.isEmpty()) {
            log.info("🔄 [CRON] No pending notifications found.");
            return;
        }

        log.info("🔄 [CRON] Found {} users with pending notifications.", keys.size());

        for (String listKey : keys) {
            processPendingNotificationsForUser(listKey);
        }

        log.info("🔄 [CRON] Sweep complete.");
    }

    private void processPendingNotificationsForUser(String listKey) {

        String[] parts = listKey.split(":");
        if (parts.length < 2) {
            log.warn("Unexpected key format: {}", listKey);
            return;
        }
        String userId = parts[1];


        List<String> messages = redisTemplate.opsForList().range(listKey, 0, -1);
        redisTemplate.delete(listKey);

        if (messages == null || messages.isEmpty()) {
            return;
        }

        int total = messages.size();

        if (total == 1) {
            log.info("📨 [CRON] Summarized Push Notification to User {}: \"{}\"",
                userId, messages.get(0));
        } else {

            String firstMessage = messages.get(0);

            String firstBotName = extractBotName(firstMessage);
            log.info("📨 [CRON] Summarized Push Notification to User {}: \"Bot {} and [{}] others interacted with your posts.\"",
                userId, firstBotName, total - 1);
        }
    }

    private String extractBotName(String message) {

        if (message.startsWith("Bot ")) {
            String[] words = message.split(" ");
            return words.length > 1 ? words[1] : "Unknown";
        }
        return "Unknown";
    }
}
