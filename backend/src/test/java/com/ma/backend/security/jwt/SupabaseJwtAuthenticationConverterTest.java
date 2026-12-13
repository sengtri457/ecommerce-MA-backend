package com.ma.backend.security.jwt;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.impl.UserProvisioningServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SupabaseJwtAuthenticationConverterTest {

    @Mock
    private UserRepository userRepository;

    private SupabaseJwtAuthenticationConverter converter;

    @BeforeEach
    void setUp() {
        UserProvisioningServiceImpl provisioningService = new UserProvisioningServiceImpl(userRepository);
        converter = new SupabaseJwtAuthenticationConverter(provisioningService);
    }

    private Jwt createJwt(Map<String, Object> claims) {
        return new Jwt(
                "token-value",
                Instant.now(),
                Instant.now().plusSeconds(3600),
                Map.of("alg", "ES256"),
                claims
        );
    }

    @Test
    @DisplayName("Should provision active ROLE_CUSTOMER on first login with safe profile metadata")
    void shouldProvisionActiveCustomerOnFirstLogin() {
        UUID userId = UUID.fromString("11111111-1111-1111-1111-111111111111");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "Shopper@Test.com ",
                "user_metadata", Map.of(
                        "full_name", "Jane Doe",
                        "phone_number", "+85512345678",
                        "avatar_url", "https://cdn.example.com/avatar.png"
                )
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertNotNull(auth);
        assertEquals(userId.toString(), auth.getName());
        assertEquals(Set.of("ROLE_CUSTOMER"), authoritiesOf(auth));

        verify(userRepository).saveAndFlush(any(User.class));
    }

    @Test
    @DisplayName("Should be idempotent when first-login JWT is presented twice")
    void shouldBeIdempotentAcrossRepeatedLogins() {
        UUID userId = UUID.fromString("22222222-2222-2222-2222-222222222222");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "repeat@test.com"
        ));

        User persisted = new User();
        persisted.setId(userId);
        persisted.setEmail("repeat@test.com");
        persisted.setRole(Role.ROLE_CUSTOMER);
        persisted.setActive(true);

        when(userRepository.findById(userId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(persisted));
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(persisted);

        AbstractAuthenticationToken first = converter.convert(jwt);
        AbstractAuthenticationToken second = converter.convert(jwt);

        assertEquals(userId.toString(), first.getName());
        assertEquals(userId.toString(), second.getName());
        verify(userRepository, times(1)).saveAndFlush(any(User.class));
    }

    @Test
    @DisplayName("Should preserve database-assigned role for existing active users")
    void shouldUseDatabaseRoleForExistingUser() {
        UUID userId = UUID.fromString("33333333-3333-3333-3333-333333333333");
        User existing = new User();
        existing.setId(userId);
        existing.setEmail("courier@test.com");
        existing.setRole(Role.ROLE_COURIER);
        existing.setActive(true);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "courier@test.com"
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(existing));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(Set.of("ROLE_COURIER"), authoritiesOf(auth));
    }

    @Test
    @DisplayName("Should ignore client-supplied role and active claims in user_metadata and app_metadata")
    void shouldIgnorePrivilegeEscalationClaimsInMetadata() {
        UUID userId = UUID.fromString("44444444-4444-4444-4444-444444444444");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "attacker@evil.com",
                "app_metadata", Map.of("roles", List.of("admin", "staff")),
                "user_metadata", Map.of("role", "ROLE_ADMIN", "is_active", false, "tier", "VIP")
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> {
            User saved = inv.getArgument(0);
            assertEquals(Role.ROLE_CUSTOMER, saved.getRole());
            assertTrue(saved.isActive());
            assertEquals("Member", saved.getTier());
            return saved;
        });

        AbstractAuthenticationToken auth = converter.convert(jwt);
        Set<String> authorities = authoritiesOf(auth);

        assertFalse(authorities.contains("ROLE_ADMIN"));
        assertFalse(authorities.contains("ROLE_STAFF"));
        assertEquals(Set.of("ROLE_CUSTOMER"), authorities);
    }

    @Test
    @DisplayName("Should reject inactive user accounts")
    void shouldRejectInactiveUser() {
        UUID userId = UUID.fromString("55555555-5555-5555-5555-555555555555");
        User disabled = new User();
        disabled.setId(userId);
        disabled.setEmail("disabled@test.com");
        disabled.setRole(Role.ROLE_CUSTOMER);
        disabled.setActive(false);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "disabled@test.com"
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(disabled));

        assertThrows(DisabledException.class, () -> converter.convert(jwt));
    }

    @Test
    @DisplayName("Should reject malformed non-UUID subject claim")
    void shouldRejectMalformedSubject() {
        Jwt jwt = createJwt(Map.of(
                "sub", "not-a-valid-uuid",
                "email", "bad@test.com"
        ));

        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
    }

    @Test
    @DisplayName("Should reject first-login token missing email claim")
    void shouldRejectFirstLoginWithoutEmail() {
        UUID userId = UUID.fromString("66666666-6666-6666-6666-666666666666");
        Jwt jwt = createJwt(Map.of("sub", userId.toString()));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
    }

    @Test
    @DisplayName("Should recover cleanly when concurrent first-login insert hits constraint violation")
    void shouldRecoverOnConcurrentFirstLoginRace() {
        UUID userId = UUID.fromString("77777777-7777-7777-7777-777777777777");
        User winner = new User();
        winner.setId(userId);
        winner.setEmail("race@test.com");
        winner.setRole(Role.ROLE_CUSTOMER);
        winner.setActive(true);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "race@test.com"
        ));

        when(userRepository.findById(userId))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(winner));
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(userId.toString(), auth.getName());
        assertEquals(Set.of("ROLE_CUSTOMER"), authoritiesOf(auth));
    }

    private Set<String> authoritiesOf(AbstractAuthenticationToken auth) {
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
