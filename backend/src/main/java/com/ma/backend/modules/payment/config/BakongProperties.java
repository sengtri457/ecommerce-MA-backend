package com.ma.backend.modules.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "bakong")
public class BakongProperties {

    private Api api = new Api();
    private Khqr khqr = new Khqr();

    @Getter
    @Setter
    public static class Api {
        private String baseUrl = "https://api-bakong.nbc.gov.kh";
        private String token = "";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;
        private String userAgent = "Mozilla/5.0 (compatible; MA-Ecommerce-Backend/1.0)";
        private int maxRetries = 1;
        private long retryBackoffMs = 500;
    }

    @Getter
    @Setter
    public static class Khqr {
        private String merchantAccountId = "ma_atelier@bkrt";
        private String accountType = "INDIVIDUAL";
        private String merchantName = "MA Atelier";
        private String merchantCity = "Phnom Penh";
        private String merchantId = "";
        private String acquiringBank = "";
        private int expiryMinutes = 15;
        private String deepLinkBaseUrl = "";

        public Duration expiryDuration() {
            return Duration.ofMinutes(expiryMinutes > 0 ? expiryMinutes : 15);
        }
    }
}
