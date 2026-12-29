package com.ma.backend.config;

import io.swagger.v3.oas.models.OpenAPI;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileConfigurationTest {

    @Test
    void defaultPropertiesDoNotImportSupabaseOrRequireSupabaseJwt() throws IOException {
        ClassPathResource resource = new ClassPathResource("application.properties");
        String content = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertFalse(content.contains("application-supabase.properties"),
                "application.properties must not unconditionally import application-supabase.properties");
        assertFalse(content.contains("spring.security.oauth2.resourceserver.jwt"),
                "Default profile must not require Supabase OAuth2 JWT properties");

        Properties props = new Properties();
        try (var in = resource.getInputStream()) {
            props.load(in);
        }
        assertEquals("${APP_SECURITY_MODE:dev-basic}", props.getProperty("app.security.mode"));
    }

    @Test
    void supabasePropertiesUseStandardSupabaseUrlVariableWithoutTypo() throws IOException {
        ClassPathResource resource = new ClassPathResource("application-supabase.properties");
        String content = new String(resource.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        assertFalse(content.contains("SUPABASE_SOTRAGE_URL"),
                "Typo SUPABASE_SOTRAGE_URL must not remain in application-supabase.properties");

        Properties props = new Properties();
        try (var in = resource.getInputStream()) {
            props.load(in);
        }
        assertEquals("${SUPABASE_URL}", props.getProperty("supabase.url"));
        assertEquals("supabase-jwt", props.getProperty("app.security.mode"));
    }

    @Test
    void supabasePropertiesEnforceAuthenticatedJwtAudienceAndConfigurableAlgorithms() throws IOException {
        ClassPathResource resource = new ClassPathResource("application-supabase.properties");
        Properties props = new Properties();
        try (var in = resource.getInputStream()) {
            props.load(in);
        }
        assertEquals(
                "${SUPABASE_JWS_ALGORITHMS:ES256}",
                props.getProperty("spring.security.oauth2.resourceserver.jwt.jws-algorithms")
        );
        assertEquals(
                "${SUPABASE_JWT_AUDIENCES:authenticated}",
                props.getProperty("spring.security.oauth2.resourceserver.jwt.audiences")
        );
    }

    @Test
    void supabaseValidatorFailsFastWhenRequiredPropertiesAreMissing() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://${SUPABASE_DB_HOST}:5432/postgres")
                .withProperty("spring.datasource.username", "")
                .withProperty("supabase.url", "${SUPABASE_URL}");

        SupabaseProfileConfigValidator validator = new SupabaseProfileConfigValidator(env);

        IllegalStateException ex = assertThrows(IllegalStateException.class, validator::validateRequiredProperties);
        assertTrue(ex.getMessage().contains("SUPABASE_DB_HOST"));
        assertTrue(ex.getMessage().contains("SUPABASE_DB_USER"));
        assertTrue(ex.getMessage().contains("SUPABASE_DB_PASSWORD"));
        assertTrue(ex.getMessage().contains("SUPABASE_PROJECT_REF"));
        assertTrue(ex.getMessage().contains("SUPABASE_URL"));
        assertTrue(ex.getMessage().contains("SUPABASE_SERVICE_ROLE_KEY"));
    }

    @Test
    void supabaseValidatorPassesWhenAllRequiredPropertiesAreResolved() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://db.example.supabase.co:5432/postgres?sslmode=require")
                .withProperty("spring.datasource.username", "postgres.ref")
                .withProperty("spring.datasource.password", "test-password")
                .withProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri", "https://ref.supabase.co/auth/v1")
                .withProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", "https://ref.supabase.co/auth/v1/.well-known/jwks.json")
                .withProperty("supabase.url", "https://ref.supabase.co")
                .withProperty("supabase.service-role-key", "test-service-role-key");

        SupabaseProfileConfigValidator validator = new SupabaseProfileConfigValidator(env);

        assertDoesNotThrow(validator::validateRequiredProperties);
    }

    @Test
    void bakongConfigurationIsExternalizedWithoutHardcodedSecrets() throws IOException {
        ClassPathResource resource = new ClassPathResource("application.properties");
        Properties props = new Properties();
        try (var in = resource.getInputStream()) {
            props.load(in);
        }
        assertEquals("${BAKONG_API_BASE_URL:https://api-bakong.nbc.gov.kh}", props.getProperty("bakong.api.base-url"));
        assertEquals("${BAKONG_API_TOKEN:}", props.getProperty("bakong.api.token"));
        assertEquals("${BAKONG_MERCHANT_ACCOUNT_ID:ma_atelier@bkrt}", props.getProperty("bakong.khqr.merchant-account-id"));
        assertEquals("${BAKONG_KHQR_EXPIRY_MINUTES:5}", props.getProperty("bakong.khqr.expiry-minutes"));
        assertEquals("${PAYMENT_EXPIRY_MINUTES:5}", props.getProperty("app.payment.expiry.ttl-minutes"));
        assertEquals("${PAYMENT_EXPIRY_WORKER_ENABLED:true}", props.getProperty("app.payment.expiry.enabled"));
        assertEquals("true", props.getProperty("management.endpoint.health.probes.enabled"));
        assertTrue(props.getProperty("logging.pattern.console", "").contains("requestId"));
        assertEquals("0", props.getProperty("spring.flyway.baseline-version"));
    }

    @Test
    void openApiRegistersBearerAndBasicSchemesWithoutWhitespaceTypo() {
        OpenAPI openApi = new OpenApiConfig().customOpenAPI();
        assertTrue(openApi.getComponents().getSecuritySchemes().containsKey("bearerAuth"));
        assertTrue(openApi.getComponents().getSecuritySchemes().containsKey("basicAuth"));
        assertFalse(openApi.getComponents().getSecuritySchemes().containsKey(" basicAuth"));
    }
}
