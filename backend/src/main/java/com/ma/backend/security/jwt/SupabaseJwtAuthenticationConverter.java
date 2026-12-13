package com.ma.backend.security.jwt;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.service.UserProvisioningService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SupabaseJwtAuthenticationConverter
        implements Converter<Jwt, AbstractAuthenticationToken> {

    private final UserProvisioningService userProvisioningService;

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = userProvisioningService.resolveOrProvisionFromJwt(jwt);
        SimpleGrantedAuthority authority = new SimpleGrantedAuthority(user.getRole().name());

        return new JwtAuthenticationToken(
                jwt,
                List.of(authority),
                user.getId().toString()
        );
    }
}
