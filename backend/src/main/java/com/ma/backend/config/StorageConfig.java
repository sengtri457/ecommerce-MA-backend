package com.ma.backend.config;

import com.ma.backend.common.storage.SupabaseProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(SupabaseProperties.class)
public class StorageConfig {

    @Bean
    public RestClient supabaseRestClient() {
        return RestClient.create();
    }
}
