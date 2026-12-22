package com.ma.backend.modules.recommendation.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

@Configuration
@EnableCaching
@EnableConfigurationProperties(RecommendationProperties.class)
public class RecommendationCacheConfig {

    public static final String SIMILAR_PRODUCTS_CACHE = "similarProducts";
    public static final String TRENDING_FALLBACK_CACHE = "trendingFallback";
    public static final String FOR_YOU_CACHE = "forYou";

    @Bean
    public CacheManager cacheManager(RecommendationProperties properties) {
        RecommendationProperties.CacheSettings cache = properties.getCache();
        SimpleCacheManager manager = new SimpleCacheManager();
        manager.setCaches(List.of(
                buildCache(SIMILAR_PRODUCTS_CACHE, cache.getSimilarTtlSeconds(), cache.getSimilarMaxSize()),
                buildCache(TRENDING_FALLBACK_CACHE, cache.getTrendingTtlSeconds(), cache.getTrendingMaxSize()),
                buildCache(FOR_YOU_CACHE, cache.getForYouTtlSeconds(), cache.getForYouMaxSize())
        ));
        return manager;
    }

    private CaffeineCache buildCache(String name, long ttlSeconds, long maxSize) {
        long safeTtl = Math.max(ttlSeconds, 1);
        long safeMaxSize = Math.max(maxSize, 1);
        return new CaffeineCache(
                name,
                Caffeine.newBuilder()
                        .expireAfterWrite(Duration.ofSeconds(safeTtl))
                        .maximumSize(safeMaxSize)
                        .build()
        );
    }
}
