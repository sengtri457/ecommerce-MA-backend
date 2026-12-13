package com.ma.backend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;

/**
 * Development-only in-memory users for dev-basic authentication.
 */
@Configuration
public class DevUserConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    @ConditionalOnProperty(
            name = "app.security.mode",
            havingValue = "dev-basic",
            matchIfMissing = true
    )
    public UserDetailsService userDetailsService(
            PasswordEncoder passwordEncoder,
            @Value("${app.security.dev.admin.username}") String adminUsername,
            @Value("${app.security.dev.admin.password}") String adminPassword,
            @Value("${app.security.dev.customer.username}") String customerUsername,
            @Value("${app.security.dev.customer.password}") String customerPassword,
            @Value("${app.security.dev.staff.username}") String staffUsername,
            @Value("${app.security.dev.staff.password}") String staffPassword
    ) {
        UserDetails admin = User.builder()
                .username(adminUsername)
                .password(passwordEncoder.encode(adminPassword))
                .roles("ADMIN")
                .build();

        UserDetails customer = User.builder()
                .username(customerUsername)
                .password(passwordEncoder.encode(customerPassword))
                .roles("CUSTOMER")
                .build();

        UserDetails staff = User.builder()
                .username(staffUsername)
                .password(passwordEncoder.encode(staffPassword))
                .roles("STAFF")
                .build();

        return new InMemoryUserDetailsManager(admin, customer, staff);
    }
}
