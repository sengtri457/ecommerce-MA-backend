package com.ma.backend.modules.inventory.service;

import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.dto.ReservationItemCommand;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface InventoryReservationService {

    Duration DEFAULT_RESERVATION_TTL = Duration.ofMinutes(15);

    List<InventoryReservationSummary> reserveStock(
            String reservationKey,
            UUID userId,
            UUID orderId,
            List<ReservationItemCommand> items,
            Duration ttl
    );

    List<InventoryReservationSummary> attachOrder(String reservationKey, UUID orderId);

    List<InventoryReservationSummary> consumeReservations(String reservationKey);

    List<InventoryReservationSummary> consumeByOrderId(UUID orderId);

    List<InventoryReservationSummary> releaseReservations(String reservationKey, String reason);

    List<InventoryReservationSummary> releaseByOrderId(UUID orderId, String reason);

    List<InventoryReservationSummary> expireByOrderId(UUID orderId, String reason);

    int expireOverdueReservations();

    int expireOverdueOrphanReservations(Instant cutoff);

    List<InventoryReservationSummary> getReservationsByKey(String reservationKey);

    List<InventoryReservationSummary> getReservationsByOrderId(UUID orderId);
}
