package com.ma.backend.modules.user.dto.request;

import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import lombok.Data;

@Data
public class AdminUserFilterRequest {
    private String searchTerm;
    private Role role;
    private Boolean active;
    private AuthProvider authProvider;
}
