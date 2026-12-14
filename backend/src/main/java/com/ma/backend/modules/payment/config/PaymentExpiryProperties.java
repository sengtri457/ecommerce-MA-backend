package com.ma.backend.modules.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.payment.expiry")
public class PaymentExpiryProperties {

    private boolean enabled = true;
    private int ttlMinutes = 15;
    private int graceSeconds = 30;
    private long pollIntervalMs = 60000L;
    private int batchSize = 50;
    private int maxRetries = 3;
    private long retryBackoffMs = 200L;

    public Duration ttlDuration() {
        return Duration.ofMinutes(ttlMinutes > 0 ? ttlMinutes : 15);
    }

    public Duration graceDuration() {
        return Duration.ofSeconds(Math.max(graceSeconds, 0));
    }
}
