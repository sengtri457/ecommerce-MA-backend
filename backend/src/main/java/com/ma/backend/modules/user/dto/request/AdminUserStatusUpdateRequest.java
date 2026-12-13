package com.ma.backend.modules.user.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminUserStatusUpdateRequest {

    @NotNull(message = "Active status is required")
    private Boolean active;

    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;
}
