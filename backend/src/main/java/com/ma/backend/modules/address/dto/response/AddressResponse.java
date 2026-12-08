package com.ma.backend.modules.address.dto.response;

import lombok.Data;

import java.time.Instant;
import java.util.UUID;

@Data
public class AddressResponse {

    private UUID id;
    private String label;
    private String recipientName;
    private String phone;
    private String street;
    private String city;
    private String country;
    private String postalCode;

    private Double latitude;
    private Double longitude;

    private boolean isDefault;

    private Instant createdAt;
}