package com.ma.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class CorsConfigTest {

    @Test
    void allowsAnyLocalhostAndLoopbackPortWhileRejectingUntrustedOrigins() {
        CorsConfig corsConfig = new CorsConfig();
        ReflectionTestUtils.setField(
                corsConfig,
                "allowedOrigins",
                List.of("http://localhost:*", "http://127.0.0.1:*")
        );

        CorsConfigurationSource source = corsConfig.corsConfigurationSource();
        CorsConfiguration configuration = source.getCorsConfiguration(
                new MockHttpServletRequest("OPTIONS", "/api/v1/storefront/banners")
        );

        assertNotNull(configuration);
        assertEquals("http://localhost:3000", configuration.checkOrigin("http://localhost:3000"));
        assertEquals("http://localhost:5173", configuration.checkOrigin("http://localhost:5173"));
        assertEquals("http://localhost:54321", configuration.checkOrigin("http://localhost:54321"));
        assertEquals("http://127.0.0.1:54321", configuration.checkOrigin("http://127.0.0.1:54321"));
        assertNull(configuration.checkOrigin("https://evil.example.com"));
        assertNull(configuration.checkOrigin("http://localhost.evil.com:3000"));
    }

    @Test
    void supportsExactProductionOrigins() {
        CorsConfig corsConfig = new CorsConfig();
        ReflectionTestUtils.setField(
                corsConfig,
                "allowedOrigins",
                List.of("https://shop.example.com")
        );

        CorsConfigurationSource source = corsConfig.corsConfigurationSource();
        CorsConfiguration configuration = source.getCorsConfiguration(
                new MockHttpServletRequest("OPTIONS", "/api/v1/storefront/banners")
        );

        assertNotNull(configuration);
        assertEquals("https://shop.example.com", configuration.checkOrigin("https://shop.example.com"));
        assertNull(configuration.checkOrigin("http://localhost:3000"));
    }
}
