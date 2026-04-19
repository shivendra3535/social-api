package com.assignment.socialapi.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;


@Service
@RequiredArgsConstructor
@Slf4j
public class GuardrailService {

    private final RedisTemplate<String, String> redisTemplate;

    @Value("${app.redis.horizontal-cap:100}")
    private int horizontalCap;

    @Value("${app.redis.vertical-cap:20}")
    private int verticalCap;

    @Value("${app.redis.bot-cooldown-ttl:600}")
    private long botCooldownTtl;


    private static final String ATOMIC_INCREMENT_SCRIPT =
        "local current = redis.call('INCR', KEYS[1]) " +
        "return current";


    private static final String SET_NX_TTL_SCRIPT =
        "return redis.call('SET', KEYS[1], '1', 'NX', 'EX', ARGV[1])";

    public void incrementViralityScore(Long postId, InteractionType type) {
        String key = RedisKeys.viralityScore(postId);
        redisTemplate.opsForValue().increment(key, type.getPoints());
        log.debug("Virality score for post {} incremented by {} ({}). Total: {}",
            postId, type.getPoints(), type, getViralityScore(postId));
    }

    public long getViralityScore(Long postId) {
        String val = redisTemplate.opsForValue().get(RedisKeys.viralityScore(postId));
        return val == null ? 0L : Long.parseLong(val);
    }


    public boolean tryIncrementBotCount(Long postId) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>(ATOMIC_INCREMENT_SCRIPT, Long.class);
        String key = RedisKeys.botCount(postId);

        Long newCount = redisTemplate.execute(script, List.of(key));

        if (newCount == null) {
            log.error("Redis Lua script returned null for botCount key: {}", key);
            return false;
        }

        if (newCount > horizontalCap) {

            redisTemplate.opsForValue().decrement(key);
            log.warn("Horizontal cap reached for post {}. Bot count: {}", postId, newCount - 1);
            return false;
        }

        log.debug("Bot count for post {} is now {}/{}", postId, newCount, horizontalCap);
        return true;
    }

    public long getBotCount(Long postId) {
        String val = redisTemplate.opsForValue().get(RedisKeys.botCount(postId));
        return val == null ? 0L : Long.parseLong(val);
    }


    public boolean isDepthAllowed(int depthLevel) {
        return depthLevel <= verticalCap;
    }


    public boolean tryAcquireBotCooldown(Long botId, Long humanId) {
        String key = RedisKeys.botCooldown(botId, humanId);


        Boolean wasSet = redisTemplate.opsForValue()
            .setIfAbsent(key, "1", Duration.ofSeconds(botCooldownTtl));

        if (Boolean.TRUE.equals(wasSet)) {
            log.debug("Cooldown set for bot {} → human {}. TTL: {}s", botId, humanId, botCooldownTtl);
            return true;
        } else {
            log.warn("Cooldown active: bot {} cannot interact with human {} yet.", botId, humanId);
            return false;
        }
    }



    public enum InteractionType {
        BOT_REPLY(1),
        HUMAN_LIKE(20),
        HUMAN_COMMENT(50);

        private final int points;

        InteractionType(int points) {
            this.points = points;
        }

        public int getPoints() {
            return points;
        }
    }
}
