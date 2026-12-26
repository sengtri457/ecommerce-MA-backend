package com.ma.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
public class CorsConfig {

    @Value("${app.cors.allowed-origins:http://localhost:5173,http://localhost:3000,http://localhost:9000}")
    private List<String> allowedOrigins;

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();

        List<String> sanitizedOrigins = allowedOrigins == null
                ? List.of()
                : allowedOrigins.stream()
                        .filter(StringUtils::hasText)
                        .map(String::trim)
                        .toList();
        // Patterns, so APP_CORS_ALLOWED_ORIGINS can hold http://localhost:* as well as exact origins.
        configuration.setAllowedOriginPatterns(sanitizedOrigins);

        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));

        configuration.setAllowedHeaders(List.of(
                "Authorization",
                "Origin",
                "Content-Type",
                "Accept",
                "X-Request-ID",
                "Idempotency-Key"
        ));

        configuration.setExposedHeaders(List.of("Location", "X-Request-ID"));

        configuration.setAllowCredentials(false);

        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/api/**", configuration);

        return source;
    }
}
