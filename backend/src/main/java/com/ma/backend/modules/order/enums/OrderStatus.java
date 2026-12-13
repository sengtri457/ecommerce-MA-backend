package com.ma.backend.modules.order.enums;

public enum OrderStatus {
    PAYMENT_PENDING,
    PAID,
    PROCESSING,
    READY_FOR_PICKUP,
    DISPATCHED,
    OUT_FOR_DELIVERY,
    DELIVERED,
    CANCELLED,
    REFUNDED
}
