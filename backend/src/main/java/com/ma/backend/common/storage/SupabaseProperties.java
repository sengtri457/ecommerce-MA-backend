package com.ma.backend.common.storage;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Getter
@Setter
@ConfigurationProperties(prefix = "supabase")
public class SupabaseProperties {
    private String url;
    private String serviceRoleKey;
    private String productBucket;
    private long maxImageSizeBytes = 5 * 1024 * 1024;
    private int maxProductImages = 8;
    private int connectTimeoutMs = 5000;
    private int readTimeoutMs = 15000;
}
