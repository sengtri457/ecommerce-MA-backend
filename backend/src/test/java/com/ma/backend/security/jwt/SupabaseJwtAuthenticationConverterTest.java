package com.ma.backend.security.jwt;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class SupabaseJwtAuthenticationConverterTest {

    private SupabaseJwtAuthenticationConverter converter;

//    @BeforeEach
//    void setUp() {
//        converter = new SupabaseJwtAuthenticationConverter();
//    }

    private Jwt createJwt(Map<String, Object> claims) {
        return new Jwt(
                "token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "RS256"),
                claims
        );
    }

    @Test
    @DisplayName("Should assign ROLE_CUSTOMER by default when no metadata or roles exist")
    void shouldDefaultToRoleCustomerWhenNoRolesExist() {
        Jwt jwt = createJwt(Map.of(
                "sub", "11111111-1111-1111-1111-111111111111",
                "email", "shopper@test.com"
        ));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);
        assertEquals("11111111-1111-1111-1111-111111111111", auth.getName());

        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        assertEquals(Set.of("ROLE_CUSTOMER"), authorities);
    }

    @Test
    @DisplayName("Should extract multiple roles from app_metadata.roles list")
    void shouldExtractRolesFromAppMetadataList() {
        Jwt jwt = createJwt(Map.of(
                "sub", "22222222-2222-2222-2222-222222222222",
                "app_metadata", Map.of("roles", List.of("admin", "courier"))
        ));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);

        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        assertEquals(Set.of("ROLE_ADMIN", "ROLE_COURIER"), authorities);
    }

    @Test
    @DisplayName("Should strictly ignore client-supplied user_metadata.role and default to ROLE_CUSTOMER")
    void shouldIgnoreUserMetadataRoleAndDefaultToCustomer() {
        // In Supabase, user_metadata is client-writable (via supabase.auth.updateUser).
        // Even if an attacker supplies user_metadata: {"role": "ADMIN"}, the converter MUST ignore it.
        Jwt jwt = createJwt(Map.of(
                "sub", "attacker-uuid-666",
                "email", "attacker@evil.com",
                "app_metadata", Map.of(), // No admin authority granted by server
                "user_metadata", Map.of("role", "ADMIN") // Client-supplied role
        ));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);

        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        // Assert that ROLE_ADMIN was NOT assigned and default ROLE_CUSTOMER is assigned instead
        assertFalse(authorities.contains("ROLE_ADMIN"),
                "SECURITY REGRESSION: user_metadata allowed unprivileged user to claim ROLE_ADMIN!");
        assertEquals(Set.of("ROLE_CUSTOMER"), authorities);
    }

    @Test
    @DisplayName("Should handle already-prefixed ROLE_ADMIN without duplicating prefix")
    void shouldHandleAlreadyPrefixedRole() {
        Jwt jwt = createJwt(Map.of(
                "sub", "33333333-3333-3333-3333-333333333333",
                "app_metadata", Map.of("role", "ROLE_ADMIN")
        ));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);

        Set<String> authorities = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
        assertEquals(Set.of("ROLE_ADMIN"), authorities);
    }
}
