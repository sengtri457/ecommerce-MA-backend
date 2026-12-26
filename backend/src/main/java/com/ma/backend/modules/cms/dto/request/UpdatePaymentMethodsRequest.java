package com.ma.backend.modules.cms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdatePaymentMethodsRequest {

    @NotNull(message = "bakongKhqrEnabled is required")
    private Boolean bakongKhqrEnabled;

    @NotNull(message = "cashOnDeliveryEnabled is required")
    private Boolean cashOnDeliveryEnabled;

    @NotBlank(message = "defaultPaymentMethod is required")
    private String defaultPaymentMethod;
}
