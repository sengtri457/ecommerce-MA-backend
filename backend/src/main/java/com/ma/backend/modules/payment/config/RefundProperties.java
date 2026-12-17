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

    public int resolvedWindowDays() {
        return windowDays > 0 ? windowDays : 7;
    }

    public String refundPolicySummary() {
        return "Orders are eligible for a refund request within " + resolvedWindowDays()
                + " days of payment confirmation.";
    }

    public Duration windowDuration() {
        return Duration.ofDays(resolvedWindowDays());
    }
}
