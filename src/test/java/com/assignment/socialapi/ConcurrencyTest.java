package com.assignment.socialapi;

import com.assignment.socialapi.service.GuardrailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;


@SpringBootTest
@ActiveProfiles("test")
class ConcurrencyTest {

    @Autowired
    private GuardrailService guardrailService;

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    private static final Long TEST_POST_ID = 99999L;
    private static final int TOTAL_BOTS = 200;
    private static final int EXPECTED_ALLOWED = 100;

    @BeforeEach
    void cleanUp() {
        // Clear any leftover state from previous test runs
        redisTemplate.delete("post:" + TEST_POST_ID + ":bot_count");
        redisTemplate.delete("post:" + TEST_POST_ID + ":virality_score");
    }

    @Test
    void horizontalCap_exactlyStopsAt100_under200ConcurrentRequests() throws InterruptedException {
        ExecutorService executor = Executors.newFixedThreadPool(TOTAL_BOTS);
        CountDownLatch startGate = new CountDownLatch(1);    // holds all threads until we say go
        CountDownLatch doneLatch = new CountDownLatch(TOTAL_BOTS); // wait for all threads to finish

        AtomicInteger allowedCount = new AtomicInteger(0);
        AtomicInteger rejectedCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();


        for (int i = 0; i < TOTAL_BOTS; i++) {
            futures.add(executor.submit(() -> {
                try {
                    startGate.await();
                    boolean allowed = guardrailService.tryIncrementBotCount(TEST_POST_ID);
                    if (allowed) {
                        allowedCount.incrementAndGet();
                    } else {
                        rejectedCount.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    doneLatch.countDown();
                }
            }));
        }


        startGate.countDown();


        boolean completed = doneLatch.await(30, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(completed).as("All threads should complete within timeout").isTrue();

        System.out.println("=== Concurrency Test Results ===");
        System.out.println("Total bots: " + TOTAL_BOTS);
        System.out.println("Allowed: " + allowedCount.get());
        System.out.println("Rejected: " + rejectedCount.get());
        System.out.println("Final Redis bot_count: " + guardrailService.getBotCount(TEST_POST_ID));


        assertThat(allowedCount.get())
            .as("Exactly 100 bot comments should be allowed")
            .isEqualTo(EXPECTED_ALLOWED);

        assertThat(rejectedCount.get())
            .as("Exactly 100 bot comments should be rejected")
            .isEqualTo(TOTAL_BOTS - EXPECTED_ALLOWED);


        assertThat(guardrailService.getBotCount(TEST_POST_ID))
            .as("Redis bot_count should be exactly 100")
            .isEqualTo(EXPECTED_ALLOWED);
    }
}
