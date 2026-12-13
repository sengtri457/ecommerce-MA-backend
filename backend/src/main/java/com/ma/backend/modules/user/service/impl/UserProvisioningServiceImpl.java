package com.ma.backend.modules.user.service.impl;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.UserProvisioningService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserProvisioningServiceImpl implements UserProvisioningService {

    private static final int MAX_FULL_NAME_LENGTH = 120;
    private static final int MAX_PHONE_LENGTH = 30;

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

        Optional<User> existingUser = userRepository.findById(userId);
        if (existingUser.isPresent()) {
            return verifyActive(existingUser.get());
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
        applySafeProfileMetadata(newUser, jwt.getClaim("user_metadata"));

        try {
            return userRepository.saveAndFlush(newUser);
        } catch (DataIntegrityViolationException ex) {
            // Concurrent first-login requests can race on the same Supabase user ID.
            User racedUser = userRepository.findById(userId)
                    .orElseThrow(() -> new BadCredentialsException("Account identity conflict", ex));
            return verifyActive(racedUser);
        }
    }

    private User verifyActive(User user) {
        if (!user.isActive()) {
            throw new DisabledException("User account is inactive");
        }
        return user;
    }

    private void applySafeProfileMetadata(User user, Object metadataClaim) {
        if (!(metadataClaim instanceof Map<?, ?> metadata)) {
            return;
        }

        String fullName = firstNonBlankString(metadata, "full_name", "name");
        if (fullName != null) {
            user.setFullName(truncate(fullName, MAX_FULL_NAME_LENGTH));
        }

        String phoneNumber = firstNonBlankString(metadata, "phone_number", "phone");
        if (phoneNumber != null) {
            user.setPhoneNumber(truncate(phoneNumber, MAX_PHONE_LENGTH));
        }

        String avatarUrl = firstNonBlankString(metadata, "avatar_url");
        if (avatarUrl != null) {
            user.setAvatarUrl(avatarUrl);
        }
    }

    private String firstNonBlankString(Map<?, ?> metadata, String... keys) {
        for (String key : keys) {
            Object value = metadata.get(key);
            if (value instanceof String str && StringUtils.hasText(str)) {
                return str.trim();
            }
        }
        return null;
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
