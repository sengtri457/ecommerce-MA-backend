package com.ma.backend.modules.order.service;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.modules.order.enums.OrderStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStatusTransitionPolicyTest {

    private final OrderStatusTransitionPolicy policy = new OrderStatusTransitionPolicy();

    @Test
    void allowsCanonicalLifecycleTransitions() {
        assertTrue(policy.canTransition(OrderStatus.PAYMENT_PENDING, OrderStatus.PAID));
        assertTrue(policy.canTransition(OrderStatus.PAYMENT_PENDING, OrderStatus.CANCELLED));
        assertTrue(policy.canTransition(OrderStatus.PAID, OrderStatus.PROCESSING));
        assertTrue(policy.canTransition(OrderStatus.PROCESSING, OrderStatus.READY_FOR_PICKUP));
        assertTrue(policy.canTransition(OrderStatus.READY_FOR_PICKUP, OrderStatus.DISPATCHED));
        assertTrue(policy.canTransition(OrderStatus.DISPATCHED, OrderStatus.OUT_FOR_DELIVERY));
        assertTrue(policy.canTransition(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.DELIVERED));
        assertTrue(policy.canTransition(OrderStatus.DELIVERED, OrderStatus.REFUNDED));
        assertDoesNotThrow(() -> policy.assertCanTransition(OrderStatus.PAID, OrderStatus.PROCESSING));
    }

    @Test
    void rejectsSkippingStatesBackwardsMovesAndTerminalTransitions() {
        assertFalse(policy.canTransition(OrderStatus.PAYMENT_PENDING, OrderStatus.DELIVERED));
        assertFalse(policy.canTransition(OrderStatus.DISPATCHED, OrderStatus.CANCELLED));
        assertFalse(policy.canTransition(OrderStatus.DELIVERED, OrderStatus.PROCESSING));
        assertFalse(policy.canTransition(OrderStatus.CANCELLED, OrderStatus.PAID));
        assertFalse(policy.canTransition(OrderStatus.REFUNDED, OrderStatus.DELIVERED));

        assertThrows(ConflictException.class,
                () -> policy.assertCanTransition(OrderStatus.PAYMENT_PENDING, OrderStatus.DISPATCHED));
        assertThrows(ConflictException.class,
                () -> policy.assertCanTransition(OrderStatus.CANCELLED, OrderStatus.PROCESSING));
        assertThrows(ConflictException.class,
                () -> policy.assertCanTransition(OrderStatus.REFUNDED, OrderStatus.CANCELLED));
    }
}
