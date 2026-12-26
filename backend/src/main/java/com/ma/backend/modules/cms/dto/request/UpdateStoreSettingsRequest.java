package com.ma.backend.modules.cms.dto.request;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStoreSettingsRequest {

    @NotBlank(message = "Store name is required")
    @Size(max = 100, message = "Store name must not exceed 100 characters")
    private String storeName;

    @NotBlank(message = "Support email is required")
    @Email(message = "Support email must be valid")
    @Size(max = 150, message = "Support email must not exceed 150 characters")
    private String supportEmail;

    @NotBlank(message = "Support phone is required")
    @Size(max = 30, message = "Support phone must not exceed 30 characters")
    private String supportPhone;

    @NotBlank(message = "Currency is required")
    @Pattern(regexp = "^(USD|KHR)$", message = "Currency must be USD or KHR")
    private String currency;

    @NotNull(message = "Exchange rate (KHR) is required")
    @DecimalMin(value = "1.00", message = "Exchange rate (KHR) must be at least 1.00")
    @DecimalMax(value = "999999.99", message = "Exchange rate (KHR) must not exceed 999999.99")
    private BigDecimal exchangeRateKhr;

    @Size(max = 50, message = "VAT number must not exceed 50 characters")
    private String vatNumber;

    @NotNull(message = "autoAssignCouriers setting is required")
    private Boolean autoAssignCouriers;

    private Boolean bakongKhqrEnabled;

    private Boolean cashOnDeliveryEnabled;

    private String defaultPaymentMethod;
}
