package com.ma.backend.modules.user.dto.response;

import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserResponse {
    private UUID id;
    private String email;
    private String fullName;
    private String phoneNumber;
    private String avatarUrl;
    private String tier;
    private Role role;
    private AuthProvider authProvider;
    private List<String> linkedProviders;
    private boolean active;
    private Long ordersCount;
    private Long wishlistCount;
    private Long addressesCount;
    private Instant createdAt;
    private Instant updatedAt;
}
