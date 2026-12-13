package com.ma.backend.modules.user.dto.request;

import com.ma.backend.modules.user.enums.Role;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminUserRoleUpdateRequest {

    @NotNull(message = "Role is required")
    private Role role;

    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;
}
