package com.enterprise.rag.security;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Thread-safe sliding/fixed window in-memory rate limiter for authentication and RAG query endpoints.
 */
@Service
public class RateLimiterService {

    private final boolean enabled;
    private final int loginMaxRequests;
    private final long loginWindowMs;
    private final int queryMaxRequests;
    private final long queryWindowMs;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RateLimiterService(
            @Value("${app.rate-limit.enabled:true}") boolean enabled,
            @Value("${app.rate-limit.login-max-requests:15}") int loginMaxRequests,
            @Value("${app.rate-limit.login-window-seconds:60}") long loginWindowSeconds,
            @Value("${app.rate-limit.query-max-requests:30}") int queryMaxRequests,
            @Value("${app.rate-limit.query-window-seconds:60}") long queryWindowSeconds
    ) {
        this.enabled = enabled;
        this.loginMaxRequests = Math.max(1, loginMaxRequests);
        this.loginWindowMs = Math.max(1L, loginWindowSeconds) * 1000L;
        this.queryMaxRequests = Math.max(1, queryMaxRequests);
        this.queryWindowMs = Math.max(1L, queryWindowSeconds) * 1000L;
    }

    public RateLimitDecision checkLoginLimit(String key) {
        return checkLimit("login:" + key, loginMaxRequests, loginWindowMs);
    }

    public RateLimitDecision checkQueryLimit(String key) {
        return checkLimit("query:" + key, queryMaxRequests, queryWindowMs);
    }

    private RateLimitDecision checkLimit(String bucketKey, int limit, long windowMs) {
        if (!enabled) {
            return new RateLimitDecision(true, limit, 0);
        }
        long now = Instant.now().toEpochMilli();
        WindowCounter updated = counters.compute(bucketKey, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs >= windowMs) {
                return new WindowCounter(now, 1);
            }
            return new WindowCounter(existing.windowStartMs, existing.count + 1);
        });
        boolean allowed = updated.count <= limit;
        int remaining = Math.max(0, limit - updated.count);
        long retryAfterSeconds = Math.max(1L, (windowMs - (now - updated.windowStartMs) + 999L) / 1000L);
        return new RateLimitDecision(allowed, remaining, retryAfterSeconds);
    }

    public void resetAll() {
        counters.clear();
    }

    private record WindowCounter(long windowStartMs, int count) {
    }

    public record RateLimitDecision(boolean allowed, int remaining, long retryAfterSeconds) {
    }
}
