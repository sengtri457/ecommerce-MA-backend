package com.ma.backend.security.jwt;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.impl.UserProvisioningServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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

    @Test
    @DisplayName("Should provision Google OAuth user with picture, given/family name fallback, and provider metadata")
    void shouldProvisionGoogleUserWithPictureAndGivenFamilyNameFallback() {
        UUID userId = UUID.fromString("88888888-8888-8888-8888-888888888888");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "Dara.Google@Gmail.com",
                "app_metadata", Map.of(
                        "provider", "google",
                        "providers", List.of("google")
                ),
                "user_metadata", Map.of(
                        "given_name", "Sok",
                        "family_name", "Dara",
                        "picture", "https://lh3.googleusercontent.com/a/profile-pic",
                        "email_verified", true
                )
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(userId.toString(), auth.getName());
        assertEquals(Set.of("ROLE_CUSTOMER"), authoritiesOf(auth));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();
        assertEquals("dara.google@gmail.com", saved.getEmail());
        assertEquals("Sok Dara", saved.getFullName());
        assertEquals("https://lh3.googleusercontent.com/a/profile-pic", saved.getAvatarUrl());
        assertEquals(AuthProvider.GOOGLE, saved.getAuthProvider());
        assertEquals("GOOGLE", saved.getLinkedProviders());
        assertEquals(Role.ROLE_CUSTOMER, saved.getRole());
        assertTrue(saved.isActive());
    }

    @Test
    @DisplayName("Should reject Google OAuth token when email_verified is explicitly false")
    void shouldRejectGoogleUserWithExplicitlyUnverifiedEmail() {
        UUID userId = UUID.fromString("88888888-8888-8888-8888-888888888889");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "unverified@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of("email_verified", false, "full_name", "Unverified User")
        ));

        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
    }

    @Test
    @DisplayName("Should drop non-HTTPS avatar URLs from OAuth metadata")
    void shouldDropUnsafeAvatarUrlSchemesDuringProvisioning() {
        UUID userId = UUID.fromString("88888888-8888-8888-8888-88888888888a");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "xss@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of(
                        "full_name", "Safe Name",
                        "avatar_url", "javascript:alert(1)",
                        "picture", "http://insecure.example.com/pic.png"
                )
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        converter.convert(jwt);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        assertNull(captor.getValue().getAvatarUrl());
    }

    @Test
    @DisplayName("Should sync linked Google provider and backfill blank fields without overwriting user edits")
    void shouldSyncLinkedGoogleProviderAndBackfillMissingFieldsWithoutOverwritingUserEdits() {
        UUID userId = UUID.fromString("99999999-9999-9999-9999-999999999999");
        User existing = new User();
        existing.setId(userId);
        existing.setEmail("linked@gmail.com");
        existing.setFullName("Customer Custom Name");
        existing.setAvatarUrl(null);
        existing.setAuthProvider(AuthProvider.EMAIL);
        existing.setLinkedProviders("EMAIL");
        existing.setRole(Role.ROLE_CUSTOMER);
        existing.setActive(true);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "linked@gmail.com",
                "app_metadata", Map.of("provider", "email", "providers", List.of("email", "google")),
                "user_metadata", Map.of(
                        "full_name", "Google Profile Name",
                        "picture", "https://lh3.googleusercontent.com/a/linked-avatar",
                        "email_verified", true
                )
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(userId.toString(), auth.getName());
        assertEquals("Customer Custom Name", existing.getFullName());
        assertEquals("https://lh3.googleusercontent.com/a/linked-avatar", existing.getAvatarUrl());
        assertEquals(AuthProvider.EMAIL, existing.getAuthProvider());
        assertEquals("EMAIL,GOOGLE", existing.getLinkedProviders());
        verify(userRepository, times(1)).save(existing);
    }

    @Test
    @DisplayName("Should perform zero DB writes on steady-state returning Google user requests")
    void shouldNotWriteToDatabaseOnSteadyStateReturningGoogleUser() {
        UUID userId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        User existing = new User();
        existing.setId(userId);
        existing.setEmail("steady@gmail.com");
        existing.setFullName("Steady Shopper");
        existing.setAvatarUrl("https://lh3.googleusercontent.com/a/steady");
        existing.setAuthProvider(AuthProvider.GOOGLE);
        existing.setLinkedProviders("GOOGLE");
        existing.setRole(Role.ROLE_CUSTOMER);
        existing.setActive(true);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "steady@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of(
                        "full_name", "Steady Shopper",
                        "picture", "https://lh3.googleusercontent.com/a/steady",
                        "email_verified", true
                )
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(existing));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(userId.toString(), auth.getName());
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    @DisplayName("Should reject email collision when another user UUID already owns the email")
    void shouldRejectEmailCollisionAcrossDifferentSubjectUuids() {
        UUID newGoogleUserId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
        Jwt jwt = createJwt(Map.of(
                "sub", newGoogleUserId.toString(),
                "email", "taken@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google"))
        ));

        when(userRepository.findById(newGoogleUserId)).thenReturn(Optional.empty(), Optional.empty());
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint users_email_key"));

        assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
    }

    @Test
    @DisplayName("Should reject Google OAuth token when email_verified is string false or non-boolean")
    void shouldRejectGoogleUserWhenEmailVerifiedIsStringFalseOrNonBoolean() {
        UUID stringFalseId = UUID.fromString("cccccccc-cccc-cccc-cccc-ccccccccccc1");
        Jwt stringFalseJwt = createJwt(Map.of(
                "sub", stringFalseId.toString(),
                "email", "strfalse@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of("email_verified", "false")
        ));
        assertThrows(BadCredentialsException.class, () -> converter.convert(stringFalseJwt));

        UUID numericId = UUID.fromString("cccccccc-cccc-cccc-cccc-ccccccccccc2");
        Jwt numericJwt = createJwt(Map.of(
                "sub", numericId.toString(),
                "email", "numeric@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of("email_verified", 0)
        ));
        assertThrows(BadCredentialsException.class, () -> converter.convert(numericJwt));
    }

    @Test
    @DisplayName("Should fall back to valid HTTPS picture when avatar_url is unsafe and reject userinfo/http URLs")
    void shouldFallbackToValidHttpsPictureAndRejectUserInfoOrHttpUrls() {
        UUID fallbackUserId = UUID.fromString("dddddddd-dddd-dddd-dddd-ddddddddddd1");
        Jwt fallbackJwt = createJwt(Map.of(
                "sub", fallbackUserId.toString(),
                "email", "fallback@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of(
                        "avatar_url", "javascript:alert(1)",
                        "picture", "https://lh3.googleusercontent.com/a/valid-pic"
                )
        ));

        when(userRepository.findById(fallbackUserId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        converter.convert(fallbackJwt);

        ArgumentCaptor<User> fallbackCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(fallbackCaptor.capture());
        assertEquals("https://lh3.googleusercontent.com/a/valid-pic", fallbackCaptor.getValue().getAvatarUrl());

        UUID unsafeUserId = UUID.fromString("dddddddd-dddd-dddd-dddd-ddddddddddd2");
        Jwt unsafeJwt = createJwt(Map.of(
                "sub", unsafeUserId.toString(),
                "email", "unsafe@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of(
                        "avatar_url", "http://insecure.example.com/a.png",
                        "picture", "https://user:pass@evil.com/a.png"
                )
        ));

        when(userRepository.findById(unsafeUserId)).thenReturn(Optional.empty());

        converter.convert(unsafeJwt);

        ArgumentCaptor<User> unsafeCaptor = ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).saveAndFlush(unsafeCaptor.capture());
        assertNull(unsafeCaptor.getAllValues().get(1).getAvatarUrl());
    }

    @Test
    @DisplayName("Should derive primary provider from providers list when provider is omitted without phantom EMAIL")
    void shouldDerivePrimaryProviderFromProvidersListWhenProviderOmitted() {
        UUID userId = UUID.fromString("eeeeeeee-eeee-eeee-eeee-eeeeeeeeeeee");
        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "only-list@gmail.com",
                "app_metadata", Map.of("providers", List.of("google"))
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.empty());
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        converter.convert(jwt);

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();
        assertEquals(AuthProvider.GOOGLE, saved.getAuthProvider());
        assertEquals("GOOGLE", saved.getLinkedProviders());
    }

    @Test
    @DisplayName("Should preserve authProvider and linkedProviders with zero writes when providers list is omitted")
    void shouldPreserveLinkedProvidersAndAuthProviderWhenProvidersListOmitted() {
        UUID userId = UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff1");
        User existing = new User();
        existing.setId(userId);
        existing.setEmail("linked-return@gmail.com");
        existing.setFullName("Linked Customer");
        existing.setAvatarUrl("https://lh3.googleusercontent.com/a/linked");
        existing.setAuthProvider(AuthProvider.EMAIL);
        existing.setLinkedProviders("EMAIL,GOOGLE");
        existing.setRole(Role.ROLE_CUSTOMER);
        existing.setActive(true);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "linked-return@gmail.com",
                "app_metadata", Map.of("provider", "google")
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(existing));

        AbstractAuthenticationToken auth = converter.convert(jwt);
        assertEquals(userId.toString(), auth.getName());
        assertEquals(AuthProvider.EMAIL, existing.getAuthProvider());
        assertEquals("EMAIL,GOOGLE", existing.getLinkedProviders());
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    @DisplayName("Should reject inactive returning Google user with zero DB writes")
    void shouldRejectInactiveReturningGoogleUserWithoutSaving() {
        UUID userId = UUID.fromString("ffffffff-ffff-ffff-ffff-fffffffffff2");
        User disabled = new User();
        disabled.setId(userId);
        disabled.setEmail("disabled-google@gmail.com");
        disabled.setAuthProvider(AuthProvider.GOOGLE);
        disabled.setLinkedProviders("GOOGLE");
        disabled.setRole(Role.ROLE_CUSTOMER);
        disabled.setActive(false);

        Jwt jwt = createJwt(Map.of(
                "sub", userId.toString(),
                "email", "disabled-google@gmail.com",
                "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
                "user_metadata", Map.of("email_verified", true, "full_name", "Disabled Google")
        ));

        when(userRepository.findById(userId)).thenReturn(Optional.of(disabled));

        assertThrows(DisabledException.class, () -> converter.convert(jwt));
        verify(userRepository, never()).save(any(User.class));
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    private Set<String> authoritiesOf(AbstractAuthenticationToken auth) {
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }
}
