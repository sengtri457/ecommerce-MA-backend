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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.Collection;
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

    @Override
    @Transactional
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
                    "Identity conflict provisioning userId={} authProvider={}: email already linked to another user record",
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
        Object verified = userMetadata.get("email_verified");
        boolean explicitlyUnverified = Boolean.FALSE.equals(verified)
                || (verified instanceof String str && "false".equalsIgnoreCase(str.trim()));
        if (explicitlyUnverified) {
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

        if (providerClaims.hasExplicitProvider() && providerClaims.primary() != user.getAuthProvider()) {
            user.setAuthProvider(providerClaims.primary());
            dirty = true;
        }
        if (providerClaims.hasMetadata() && !providerClaims.linkedProviders().equals(user.getLinkedProviders())) {
            user.setLinkedProviders(providerClaims.linkedProviders());
            dirty = true;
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
        boolean hasProvidersList = rawProviders != null && !rawProviders.isEmpty();
        if (!hasExplicitProvider && !hasProvidersList) {
            return new ProviderClaims(AuthProvider.EMAIL, AuthProvider.EMAIL.name(), false, false);
        }

        AuthProvider primary = AuthProvider.fromSupabaseClaim(rawProvider);
        String linked = AuthProvider.normalizeLinkedProviders(primary, rawProviders);
        return new ProviderClaims(primary, linked, true, hasExplicitProvider);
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
        String candidate = firstNonBlankString(metadata, "avatar_url", "picture");
        return sanitizeHttpsUrl(candidate);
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
            if ("https".equalsIgnoreCase(uri.getScheme()) && StringUtils.hasText(uri.getHost())) {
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
            boolean hasMetadata,
            boolean hasExplicitProvider
    ) {
        boolean includesGoogle() {
            return primary == AuthProvider.GOOGLE
                    || ("," + linkedProviders + ",").contains("," + AuthProvider.GOOGLE.name() + ",");
        }
    }
}
