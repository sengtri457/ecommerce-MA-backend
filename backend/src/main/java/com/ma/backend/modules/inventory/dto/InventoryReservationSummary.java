package com.ma.backend.modules.inventory.dto;

import com.ma.backend.modules.inventory.enums.ReservationStatus;

import java.time.Instant;
import java.util.UUID;

public record InventoryReservationSummary(
        UUID id,
        String reservationKey,
        UUID orderId,
        UUID variantId,
        int quantity,
        ReservationStatus status,
        Instant expiresAt,
        Instant consumedAt,
        Instant releasedAt,
        String releaseReason
) {}
