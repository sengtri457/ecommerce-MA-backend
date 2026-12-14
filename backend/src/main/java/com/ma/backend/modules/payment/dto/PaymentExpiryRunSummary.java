package com.ma.backend.modules.payment.dto;

public record PaymentExpiryRunSummary(
        int candidatesScanned,
        int ordersExpired,
        int ordersSkipped,
        int ordersFailed,
        int orphanReservationsExpired
) {}
