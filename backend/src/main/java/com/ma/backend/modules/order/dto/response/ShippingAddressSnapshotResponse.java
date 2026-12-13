package com.ma.backend.modules.order.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShippingAddressSnapshotResponse {
    private UUID shippingAddressId;
    private String recipientName;
    private String recipientPhone;
    private String street;
    private String city;
    private String country;
}
