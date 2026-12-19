package com.arc.java_architecture.saga;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

@Service
public class NotificationQueueService {

    private static final String DEDUPLICATION_KEY = "onboarding:welcome-notification-ids";
    private static final String QUEUE_KEY = "onboarding:welcome-notification-queue";
    private static final DefaultRedisScript<Long> ENQUEUE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SADD', KEYS[1], ARGV[1]) == 1 then
                redis.call('RPUSH', KEYS[2], ARGV[2])
                redis.call('EXPIRE', KEYS[1], ARGV[3])
                redis.call('EXPIRE', KEYS[2], ARGV[3])
                return 1
            end
            return 0
            """, Long.class);
    private final StringRedisTemplate redisTemplate;
    private final CircuitBreaker circuitBreaker;

    public NotificationQueueService(
            StringRedisTemplate redisTemplate,
            CircuitBreakerRegistry circuitBreakerRegistry) {
        this.redisTemplate = redisTemplate;
        this.circuitBreaker = circuitBreakerRegistry.circuitBreaker("onboardingNotification");
    }

    public void enqueueWelcome(UUID sagaId, Long userId) {
        try {
            circuitBreaker.executeRunnable(() -> {
                Long inserted = redisTemplate.execute(
                        ENQUEUE_SCRIPT,
                        List.of(DEDUPLICATION_KEY, QUEUE_KEY),
                        sagaId.toString(),
                        sagaId + ":" + userId,
                        Long.toString(Duration.ofDays(30).toSeconds()));
                if (inserted == null) {
                    throw new IllegalStateException("Redis did not confirm the onboarding notification enqueue");
                }
            });
        } catch (RuntimeException exception) {
            throw new NotificationDeliveryException("Welcome notification queue is unavailable", exception);
        }
    }
}
