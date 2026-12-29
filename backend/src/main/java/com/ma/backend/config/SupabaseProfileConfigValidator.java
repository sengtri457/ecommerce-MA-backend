package com.ma.backend.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.util.PlaceholderResolutionException;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Fails startup early when required environment variables are missing in the supabase profile.
 */
@Slf4j
@Configuration
@Profile("supabase")
public class SupabaseProfileConfigValidator {

    private static final Pattern UNRESOLVED_PLACEHOLDER = Pattern.compile("\\$\\{[^}]+}");

    private final Environment environment;

    public SupabaseProfileConfigValidator(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validateRequiredProperties() {
        List<String> missing = new ArrayList<>();

        checkProperty(missing, "spring.datasource.url", "SUPABASE_DB_HOST");
        checkProperty(missing, "spring.datasource.username", "SUPABASE_DB_USER");
        checkProperty(missing, "spring.datasource.password", "SUPABASE_DB_PASSWORD");
        checkProperty(missing, "spring.security.oauth2.resourceserver.jwt.issuer-uri", "SUPABASE_PROJECT_REF");
        checkProperty(missing, "spring.security.oauth2.resourceserver.jwt.jwk-set-uri", "SUPABASE_PROJECT_REF / SUPABASE_JWKS_URI");
        checkProperty(missing, "supabase.url", "SUPABASE_URL");
        checkProperty(missing, "supabase.service-role-key", "SUPABASE_SERVICE_ROLE_KEY");

        if (!missing.isEmpty()) {
            throw new IllegalStateException(
                    "Missing or unresolved configuration for 'supabase' profile: "
                            + String.join(", ", missing)
            );
        }

        String corsOrigins = environment.getProperty("app.cors.allowed-origins", "");
        if (corsOrigins.contains("localhost") || corsOrigins.contains("127.0.0.1")) {
            log.warn("Supabase profile started with localhost in app.cors.allowed-origins; override APP_CORS_ALLOWED_ORIGINS for non-local environments.");
        }
        if (!StringUtils.hasText(environment.getProperty("bakong.api.token"))) {
            log.warn("BAKONG_API_TOKEN is blank; live Bakong KHQR payment verification will return 503 until configured.");
        }
        if (!StringUtils.hasText(environment.getProperty("spring.security.oauth2.resourceserver.jwt.audiences"))) {
            log.warn("spring.security.oauth2.resourceserver.jwt.audiences is blank; configure SUPABASE_JWT_AUDIENCES=authenticated to reject non-authenticated tokens.");
        }
    }

    private void checkProperty(List<String> missing, String propertyKey, String envVarName) {
        try {
            String value = environment.getProperty(propertyKey);
            if (!StringUtils.hasText(value) || UNRESOLVED_PLACEHOLDER.matcher(value).find()) {
                missing.add(envVarName + " (" + propertyKey + ")");
            }
        } catch (PlaceholderResolutionException ex) {
            missing.add(envVarName + " (" + propertyKey + ")");
        }
    }
}
