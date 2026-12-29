package com.ma.backend.modules.user.service.impl;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.UserProvisioningService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserProvisioningServiceImpl implements UserProvisioningService {

    private static final int MAX_FULL_NAME_LENGTH = 120;
    private static final int MAX_PHONE_LENGTH = 30;
    private static final int MAX_AVATAR_URL_LENGTH = 2048;

    private final UserRepository userRepository;

    // Intentionally omits an outer @Transactional wrapper so each repository call runs in its own
    // transaction; a DataIntegrityViolationException on saveAndFlush rolls back cleanly instead of
    // poisoning the PostgreSQL session (SQLState 25P02 / UnexpectedRollbackException) before recovery.
    @Override
    public User resolveOrProvisionFromJwt(Jwt jwt) {
        if (jwt == null || !StringUtils.hasText(jwt.getSubject())) {
            throw new BadCredentialsException("Invalid authentication subject");
        }

        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject().trim());
        } catch (IllegalArgumentException ex) {
            throw new BadCredentialsException("Invalid authentication subject", ex);
        }

        ProviderClaims providerClaims = extractProviderClaims(jwt.getClaim("app_metadata"));
        Map<?, ?> userMetadata = asMap(jwt.getClaim("user_metadata"));
        verifyGoogleEmailIfApplicable(providerClaims, userMetadata);

        Optional<User> existingUser = userRepository.findById(userId);
        if (existingUser.isPresent()) {
            User activeUser = verifyActive(existingUser.get());
            return syncReturningUserIfChanged(activeUser, jwt, providerClaims, userMetadata);
        }

        String rawEmail = jwt.getClaimAsString("email");
        if (!StringUtils.hasText(rawEmail)) {
            throw new BadCredentialsException("Authenticated token is missing required email claim");
        }

        User newUser = new User();
        newUser.setId(userId);
        newUser.setEmail(rawEmail.trim().toLowerCase(Locale.ROOT));
        // Privilege fields are server-controlled; never read role, active status, or tier from JWT claims.
        newUser.setRole(Role.ROLE_CUSTOMER);
        newUser.setActive(true);
        newUser.setTier("Member");
        newUser.setAuthProvider(providerClaims.primary());
        newUser.setLinkedProviders(providerClaims.linkedProviders());
        applySafeProfileMetadata(newUser, jwt, userMetadata, true);

        try {
            User saved = userRepository.saveAndFlush(newUser);
            log.info(
                    "AUDIT user_provisioned userId={} authProvider={} linkedProviders={}",
                    saved.getId(),
                    saved.getAuthProvider(),
                    saved.getLinkedProviders()
            );
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // Concurrent first-login requests can race on the same Supabase user ID.
            Optional<User> racedUser = userRepository.findById(userId);
            if (racedUser.isPresent()) {
                return verifyActive(racedUser.get());
            }
            log.warn(
                    "Identity conflict provisioning userId={} authProvider={}: data integrity constraint violated",
                    userId,
                    providerClaims.primary()
            );
            throw new BadCredentialsException("Account identity conflict", ex);
        }
    }

    private User verifyActive(User user) {
        if (!user.isActive()) {
            throw new DisabledException("User account is inactive");
        }
        return user;
    }

    private void verifyGoogleEmailIfApplicable(ProviderClaims providerClaims, Map<?, ?> userMetadata) {
        if (!providerClaims.includesGoogle() || userMetadata == null || !userMetadata.containsKey("email_verified")) {
            return;
        }
        // Note: user_metadata is client-editable in Supabase; authoritative Google email verification
        // must also be enforced in Supabase Auth provider settings.
        Object verified = userMetadata.get("email_verified");
        boolean explicitlyVerified = Boolean.TRUE.equals(verified)
                || (verified instanceof String str && "true".equalsIgnoreCase(str.trim()));
        if (!explicitlyVerified) {
            throw new BadCredentialsException("Google account email is not verified");
        }
    }

    private User syncReturningUserIfChanged(
            User user,
            Jwt jwt,
            ProviderClaims providerClaims,
            Map<?, ?> userMetadata
    ) {
        boolean dirty = false;

        // Preserve the original signup authProvider once set; only sync linkedProviders.
        if (user.getAuthProvider() == null && providerClaims.hasExplicitProvider()) {
            user.setAuthProvider(providerClaims.primary());
            dirty = true;
        }

        if (providerClaims.hasProvidersList()) {
            if (!providerClaims.linkedProviders().equals(user.getLinkedProviders())) {
                user.setLinkedProviders(providerClaims.linkedProviders());
                dirty = true;
            }
        } else if (providerClaims.hasExplicitProvider()) {
            List<String> existingLinked = AuthProvider.parseLinkedProviders(
                    user.getLinkedProviders(),
                    user.getAuthProvider()
            );
            String merged = AuthProvider.normalizeLinkedProviders(providerClaims.primary(), existingLinked);
            if (!merged.equals(user.getLinkedProviders())) {
                user.setLinkedProviders(merged);
                dirty = true;
            }
        }

        if (applySafeProfileMetadata(user, jwt, userMetadata, false)) {
            dirty = true;
        }

        if (!dirty) {
            return user;
        }

        User saved = userRepository.save(user);
        log.info(
                "AUDIT user_identity_synced userId={} authProvider={} linkedProviders={}",
                saved.getId(),
                saved.getAuthProvider(),
                saved.getLinkedProviders()
        );
        return saved;
    }

    private boolean applySafeProfileMetadata(
            User user,
            Jwt jwt,
            Map<?, ?> metadata,
            boolean isNewUser
    ) {
        boolean changed = false;

        String fullName = extractFullName(metadata);
        if (fullName != null && (isNewUser || !StringUtils.hasText(user.getFullName()))) {
            user.setFullName(truncate(fullName, MAX_FULL_NAME_LENGTH));
            changed = true;
        }

        String phoneNumber = extractPhoneNumber(jwt, metadata);
        if (phoneNumber != null && (isNewUser || !StringUtils.hasText(user.getPhoneNumber()))) {
            user.setPhoneNumber(truncate(phoneNumber, MAX_PHONE_LENGTH));
            changed = true;
        }

        String avatarUrl = extractSafeAvatarUrl(metadata);
        if (avatarUrl != null && (isNewUser || !StringUtils.hasText(user.getAvatarUrl()))) {
            user.setAvatarUrl(avatarUrl);
            changed = true;
        }

        return changed;
    }

    private ProviderClaims extractProviderClaims(Object appMetadataClaim) {
        Map<?, ?> appMetadata = asMap(appMetadataClaim);
        if (appMetadata == null) {
            return new ProviderClaims(AuthProvider.EMAIL, AuthProvider.EMAIL.name(), false, false);
        }

        String rawProvider = asNonBlankString(appMetadata.get("provider"));
        Collection<?> rawProviders = (appMetadata.get("providers") instanceof Collection<?> c) ? c : null;

        boolean hasExplicitProvider = rawProvider != null;
        String firstListProvider = firstNonBlankProvider(rawProviders);
        boolean hasProvidersList = firstListProvider != null;
        if (!hasExplicitProvider && !hasProvidersList) {
            return new ProviderClaims(AuthProvider.EMAIL, AuthProvider.EMAIL.name(), false, false);
        }

        AuthProvider primary = AuthProvider.fromSupabaseClaim(hasExplicitProvider ? rawProvider : firstListProvider);
        String linked = AuthProvider.normalizeLinkedProviders(primary, rawProviders);
        return new ProviderClaims(primary, linked, hasExplicitProvider, hasProvidersList);
    }

    private String firstNonBlankProvider(Collection<?> rawProviders) {
        if (rawProviders == null) {
            return null;
        }
        for (Object entry : rawProviders) {
            String value = asNonBlankString(entry);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String extractFullName(Map<?, ?> metadata) {
        if (metadata == null) {
            return null;
        }
        String direct = firstNonBlankString(metadata, "full_name", "name");
        if (direct != null) {
            return direct;
        }
        String givenName = asNonBlankString(metadata.get("given_name"));
        String familyName = asNonBlankString(metadata.get("family_name"));
        if (givenName != null && familyName != null) {
            return givenName + " " + familyName;
        }
        return givenName != null ? givenName : familyName;
    }

    private String extractPhoneNumber(Jwt jwt, Map<?, ?> metadata) {
        String fromMetadata = metadata != null ? firstNonBlankString(metadata, "phone_number", "phone") : null;
        if (fromMetadata != null) {
            return fromMetadata;
        }
        return asNonBlankString(jwt.getClaimAsString("phone"));
    }

    private String extractSafeAvatarUrl(Map<?, ?> metadata) {
        if (metadata == null) {
            return null;
        }
        for (String key : new String[]{"avatar_url", "picture"}) {
            String sanitized = sanitizeHttpsUrl(asNonBlankString(metadata.get(key)));
            if (sanitized != null) {
                return sanitized;
            }
        }
        return null;
    }

    private String sanitizeHttpsUrl(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_AVATAR_URL_LENGTH) {
            return null;
        }
        try {
            URI uri = URI.create(trimmed);
            if ("https".equalsIgnoreCase(uri.getScheme())
                    && StringUtils.hasText(uri.getHost())
                    && uri.getUserInfo() == null) {
                return trimmed;
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private Map<?, ?> asMap(Object claim) {
        return claim instanceof Map<?, ?> map ? map : null;
    }

    private String firstNonBlankString(Map<?, ?> metadata, String... keys) {
        for (String key : keys) {
            String value = asNonBlankString(metadata.get(key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String asNonBlankString(Object value) {
        return (value instanceof String str && StringUtils.hasText(str)) ? str.trim() : null;
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record ProviderClaims(
            AuthProvider primary,
            String linkedProviders,
            boolean hasExplicitProvider,
            boolean hasProvidersList
    ) {
        boolean includesGoogle() {
            return primary == AuthProvider.GOOGLE
                    || ("," + linkedProviders + ",").contains("," + AuthProvider.GOOGLE.name() + ",");
        }
    }
}
