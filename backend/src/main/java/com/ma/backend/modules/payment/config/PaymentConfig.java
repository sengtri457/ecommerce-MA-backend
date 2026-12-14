package com.ma.backend.modules.payment.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties({BakongProperties.class, PaymentExpiryProperties.class, RefundProperties.class})
public class PaymentConfig {

    @Bean(name = "bakongRestClient")
    public RestClient bakongRestClient(BakongProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.getApi().getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.getApi().getReadTimeoutMs()));
        return RestClient.builder()
                .baseUrl(properties.getApi().getBaseUrl())
                .requestFactory(factory)
                .build();
    }
}
