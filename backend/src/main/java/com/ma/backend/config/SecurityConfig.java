package com.ma.backend.config;

import com.ma.backend.security.handler.AuthenticationEntryPointHandler;
import com.ma.backend.security.handler.CustomAccessDeniedHandler;
import com.ma.backend.security.jwt.SupabaseJwtAuthenticationConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final AuthenticationEntryPointHandler authenticationEntryPointHandler;
    private final CustomAccessDeniedHandler customAccessDeniedHandler;
    private final SupabaseJwtAuthenticationConverter supabaseJwtAuthenticationConverter;

    @Value("${app.security.mode:dev-basic}")
    private String securityMode;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) {
        http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/scalar",
                                "/scalar/**",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml",
                                "/actuator/health",
                                "/actuator/info"
                        ).permitAll()
                        // Admin endpoints: ADMIN only can access it
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        // Public catalog GET endpoints: EVERYONE can access it
                        .requestMatchers(HttpMethod.GET,"/api/v1/catalog/**").permitAll()
                        .anyRequest().authenticated()
                )
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(authenticationEntryPointHandler)
                        .accessDeniedHandler(customAccessDeniedHandler)
                );

        // Switch between Supabase OAuth2 JWT Verification and Local In-Memory Basic Auth
        if ("supabase-jwt".equalsIgnoreCase(securityMode)) {
            http.oauth2ResourceServer(oauth2 -> oauth2
                    .jwt(jwt -> jwt.jwtAuthenticationConverter(supabaseJwtAuthenticationConverter))
                    .authenticationEntryPoint(authenticationEntryPointHandler)
                    .accessDeniedHandler(customAccessDeniedHandler)
            );
        } else {
            http.httpBasic(Customizer.withDefaults());
        }

        return http.build();
    }
}
