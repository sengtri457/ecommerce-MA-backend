package com.ma.backend.modules.address.dto.request;

import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class AddressRequest {

    @NotBlank(message = "Label cannot be empty")
    @Size(max = 50)
    private String label;

    @NotBlank(message = "Recipient name cannot be empty")
    @Size(max = 100)
    private String recipientName;

    @NotBlank(message = "Phone cannot be empty")
    @Size(max = 30)
    private String phone;

    @NotBlank(message = "Street cannot be empty")
    private String street;

    @NotBlank(message = "City cannot be empty")
    @Size(max = 100)
    private String city;

    @NotBlank(message = "Country cannot be empty")
    @Size(max = 100)
    private String country;

    @Size(max = 20)
    private String postalCode;

    private Boolean isDefault;

    @DecimalMin(value = "-90.0")
    @DecimalMax(value = "90.0")
    private Double latitude;

    @DecimalMin(value = "-180.0")
    @DecimalMax(value = "180.0")
    private Double longitude;
}