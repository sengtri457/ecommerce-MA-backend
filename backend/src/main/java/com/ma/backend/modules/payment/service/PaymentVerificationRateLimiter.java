package com.ma.backend.modules.payment.service;

import com.ma.backend.common.exception.RateLimitExceededException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class PaymentVerificationRateLimiter {

    private static final int MAX_ENTRIES = 10_000;

    private final long cooldownMs;
    private final ConcurrentHashMap<String, Instant> lastAttempts = new ConcurrentHashMap<>();

    @Autowired
    public PaymentVerificationRateLimiter(@Value("${app.payment.verify.cooldown-ms:3000}") long cooldownMs) {
        this.cooldownMs = cooldownMs;
    }

    public void checkAndRecord(String key) {
        if (cooldownMs <= 0 || key == null) {
            return;
        }
        Instant now = Instant.now();
        if (lastAttempts.size() > MAX_ENTRIES) {
            Instant expiry = now.minusMillis(cooldownMs);
            lastAttempts.entrySet().removeIf(entry -> entry.getValue().isBefore(expiry));
        }

        lastAttempts.compute(key, (k, lastAttempt) -> {
            if (lastAttempt != null && now.isBefore(lastAttempt.plusMillis(cooldownMs))) {
                throw new RateLimitExceededException("Please wait before verifying payment again.");
            }
            return now;
        });
    }
}
