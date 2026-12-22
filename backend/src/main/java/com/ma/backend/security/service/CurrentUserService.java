package com.ma.backend.security.service;

import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.user.enums.Role;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class CurrentUserService {

    public UUID getUserId() {
        Authentication authentication = requireAuthenticated();
        String principalName = (authentication instanceof JwtAuthenticationToken jwtAuth)
                ? jwtAuth.getName()
                : authentication.getName();

        try {
            return UUID.fromString(principalName);
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new UnauthorizedException("Authenticated principal does not carry a valid user UUID");
        }
    }

    public Optional<UUID> getOptionalUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        String principalName = (authentication instanceof JwtAuthenticationToken jwtAuth)
                ? jwtAuth.getName()
                : authentication.getName();
        try {
            return Optional.of(UUID.fromString(principalName));
        } catch (IllegalArgumentException | NullPointerException ex) {
            return Optional.empty();
        }
    }

    public boolean hasRole(Role role) {
        if (role == null) {
            return false;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .anyMatch(authority -> role.name().equals(authority.getAuthority()));
    }

    private Authentication requireAuthenticated() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new UnauthorizedException("Authentication is required");
        }
        return authentication;
    }
}
