package com.ma.backend.security.jwt;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class SupabaseJwtAuthenticationConverter
        implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserRepository userRepository;

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {

        // Get Supabase user ID
        UUID userId = UUID.fromString(jwt.getSubject());

        // Find application user
        User user = userRepository.findById(userId)
                .orElseThrow(() ->
                        new BadCredentialsException("User not found")
                );

        // Check account status
        if (!user.isActive()) {
            throw new BadCredentialsException("User account is disabled");
        }

        // Get role from database
        String role = user.getRole().toString();

        // Create authority
        SimpleGrantedAuthority authority =
                new SimpleGrantedAuthority(role);

        return new JwtAuthenticationToken(
                jwt,
                List.of(authority),
                userId.toString()
        );
    }
}
