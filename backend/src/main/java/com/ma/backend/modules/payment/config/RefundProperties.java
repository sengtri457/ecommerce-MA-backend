package com.ma.backend.modules.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.refund")
public class RefundProperties {

    private int windowDays = 7;

    public Duration windowDuration() {
        return Duration.ofDays(windowDays > 0 ? windowDays : 7);
    }
}
