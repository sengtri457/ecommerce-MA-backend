package com.ma.backend.modules.recommendation.service;

import com.ma.backend.common.exception.RateLimitExceededException;
import com.ma.backend.modules.recommendation.config.RecommendationProperties;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RecommendationEventRateLimiter {

    private static final int MAX_ENTRIES = 10_000;
    private static final long WINDOW_SECONDS = 60L;

    private final RecommendationProperties properties;
    private final ConcurrentHashMap<String, WindowCounter> counters = new ConcurrentHashMap<>();

    public RecommendationEventRateLimiter(RecommendationProperties properties) {
        this.properties = properties;
    }

    public void checkAndRecord(String key) {
        int maxPerMinute = properties.getEventRateLimitPerMinute();
        if (maxPerMinute <= 0 || key == null || key.isBlank()) {
            return;
        }

        Instant now = Instant.now();
        if (counters.size() > MAX_ENTRIES) {
            Instant expiryCutoff = now.minusSeconds(WINDOW_SECONDS);
            counters.entrySet().removeIf(entry -> entry.getValue().windowStart().isBefore(expiryCutoff));
        }

        counters.compute(key, (k, existing) -> {
            if (existing == null || !now.isBefore(existing.windowStart().plusSeconds(WINDOW_SECONDS))) {
                return new WindowCounter(now, 1);
            }
            if (existing.count() >= maxPerMinute) {
                throw new RateLimitExceededException("Too many recommendation events. Please try again later.");
            }
            return new WindowCounter(existing.windowStart(), existing.count() + 1);
        });
    }

    private record WindowCounter(Instant windowStart, int count) {
    }
}
