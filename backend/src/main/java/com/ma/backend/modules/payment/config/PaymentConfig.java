package com.ma.backend.modules.payment.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
@EnableConfigurationProperties({
        BakongProperties.class,
        PaymentExpiryProperties.class,
        RefundProperties.class,
        PaymentMethodProperties.class
})
public class PaymentConfig {

    private static final String DEFAULT_BAKONG_BASE_URL = "https://api-bakong.nbc.gov.kh";

    @Bean(name = "bakongRestClient")
    public RestClient bakongRestClient(BakongProperties properties) {
        int connectTimeoutMs = Math.max(properties.getApi().getConnectTimeoutMs(), 1000);
        int readTimeoutMs = Math.max(properties.getApi().getReadTimeoutMs(), 1000);

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(normalizeBaseUrl(properties.getApi().getBaseUrl()))
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(factory);

        if (StringUtils.hasText(properties.getApi().getUserAgent())) {
            builder.defaultHeader(HttpHeaders.USER_AGENT, properties.getApi().getUserAgent().trim());
        }

        return builder.build();
    }

    public static String normalizeBaseUrl(String baseUrl) {
        if (!StringUtils.hasText(baseUrl)) {
            return DEFAULT_BAKONG_BASE_URL;
        }
        String normalized = baseUrl.trim();
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized.isEmpty() ? DEFAULT_BAKONG_BASE_URL : normalized;
    }
}
