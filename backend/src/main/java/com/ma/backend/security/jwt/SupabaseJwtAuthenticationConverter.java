package com.ma.backend.security.jwt;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Converts a validated Supabase JWT into a Spring Security {@link AbstractAuthenticationToken}.
 *
 * <p>Supabase Auth tokens typically store application-level role definitions in:
 * <ul>
 *   <li>{@code app_metadata.roles} (Array or String)</li>
 *   <li>{@code user_metadata.role} (String)</li>
 * </ul>
 * This converter extracts those roles, ensures they carry the standard {@code ROLE_} prefix,
 * and sets the Supabase user UUID (claim {@code sub}) as the principal name.
 */
@Component
public class SupabaseJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private static final String ROLE_PREFIX = "ROLE_";
    private static final String DEFAULT_ROLE = "ROLE_CUSTOMER";

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new HashSet<>();

        // 1. Inspect app_metadata (secure, service-managed claims)
        Map<String, Object> appMetadata = jwt.getClaim("app_metadata");
        if (appMetadata != null) {
            Object rolesObj = appMetadata.get("roles");
            if (rolesObj instanceof List<?> list) {
                for (Object r : list) {
                    if (r != null) {
                        authorities.add(toAuthority(r.toString()));
                    }
                }
            } else if (rolesObj instanceof String str && !str.isBlank()) {
                authorities.add(toAuthority(str));
            }

            // Also check single 'role' in app_metadata
            Object singleRole = appMetadata.get("role");
            if (singleRole instanceof String str && !str.isBlank()) {
                authorities.add(toAuthority(str));
            }
        }

        // 2. Fallback to user_metadata (user profile claims)
        Map<String, Object> userMetadata = jwt.getClaim("user_metadata");
        if (userMetadata != null && userMetadata.containsKey("role")) {
            Object roleObj = userMetadata.get("role");
            if (roleObj != null && !roleObj.toString().isBlank()) {
                authorities.add(toAuthority(roleObj.toString()));
            }
        }

        // 3. Fallback: authenticated user without custom claims defaults to ROLE_CUSTOMER
        if (authorities.isEmpty()) {
            authorities.add(new SimpleGrantedAuthority(DEFAULT_ROLE));
        }

        return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
    }

    private GrantedAuthority toAuthority(String rawRole) {
        String clean = rawRole.trim().toUpperCase();
        if (!clean.startsWith(ROLE_PREFIX)) {
            clean = ROLE_PREFIX + clean;
        }
        return new SimpleGrantedAuthority(clean);
    }
}
