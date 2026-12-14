package com.ma.backend.config;

import com.ma.backend.common.storage.SupabaseProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(SupabaseProperties.class)
public class StorageConfig {

    @Bean(name = "supabaseRestClient")
    public RestClient supabaseRestClient(SupabaseProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(Math.max(properties.getConnectTimeoutMs(), 1000)));
        factory.setReadTimeout(Duration.ofMillis(Math.max(properties.getReadTimeoutMs(), 1000)));
        return RestClient.builder()
                .requestFactory(factory)
                .build();
    }
}
