package com.ma.backend.modules.cms.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentMethodOptionResponse {
    private String code;
    private String label;
    private String description;
    private boolean enabled;
    private Boolean isDefault;
    private String unavailableReason;
}
