package com.ma.backend.security.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CurrentUserServiceTest {

    private final CurrentUserService currentUserService = new CurrentUserService();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getOptionalUserIdReturnsEmptyWhenUnauthenticatedOrAnonymous() {
        SecurityContextHolder.clearContext();
        assertTrue(currentUserService.getOptionalUserId().isEmpty());

        AnonymousAuthenticationToken anonymous = new AnonymousAuthenticationToken(
                "anon-key",
                "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")
        );
        SecurityContextHolder.getContext().setAuthentication(anonymous);
        assertTrue(currentUserService.getOptionalUserId().isEmpty());
    }

    @Test
    void getOptionalUserIdReturnsEmptyForNonUuidPrincipal() {
        UsernamePasswordAuthenticationToken basicAuth = new UsernamePasswordAuthenticationToken(
                "customer",
                "n/a",
                AuthorityUtils.createAuthorityList("ROLE_CUSTOMER")
        );
        SecurityContextHolder.getContext().setAuthentication(basicAuth);

        assertTrue(currentUserService.getOptionalUserId().isEmpty());
    }

    @Test
    void getOptionalUserIdResolvesValidUuidFromStandardAndJwtPrincipals() {
        UUID userId = UUID.randomUUID();
        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                userId.toString(),
                "n/a",
                AuthorityUtils.createAuthorityList("ROLE_CUSTOMER")
        );
        SecurityContextHolder.getContext().setAuthentication(auth);
        assertEquals(Optional.of(userId), currentUserService.getOptionalUserId());

        UUID jwtUserId = UUID.randomUUID();
        Jwt jwt = new Jwt(
                "token",
                Instant.now(),
                Instant.now().plusSeconds(300),
                Map.of("alg", "ES256"),
                Map.of("sub", jwtUserId.toString())
        );
        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt, AuthorityUtils.createAuthorityList("ROLE_CUSTOMER"))
        );
        assertEquals(Optional.of(jwtUserId), currentUserService.getOptionalUserId());
    }
}
