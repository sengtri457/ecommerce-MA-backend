package com.ma.backend.modules.order.service;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.modules.order.enums.OrderStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
public class OrderStatusTransitionPolicy {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = buildTransitions();

    public boolean canTransition(OrderStatus from, OrderStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED_TRANSITIONS.getOrDefault(from, Set.of()).contains(to);
    }

    public void assertCanTransition(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new ConflictException(
                    "Invalid order status transition from " + from + " to " + to + "."
            );
        }
    }

    private static Map<OrderStatus, Set<OrderStatus>> buildTransitions() {
        Map<OrderStatus, Set<OrderStatus>> map = new EnumMap<>(OrderStatus.class);
        map.put(OrderStatus.PAYMENT_PENDING, EnumSet.of(OrderStatus.PAID, OrderStatus.CANCELLED));
        map.put(OrderStatus.PAID, EnumSet.of(OrderStatus.PROCESSING, OrderStatus.CANCELLED, OrderStatus.REFUNDED));
        map.put(OrderStatus.PROCESSING, EnumSet.of(OrderStatus.READY_FOR_PICKUP, OrderStatus.CANCELLED, OrderStatus.REFUNDED));
        map.put(OrderStatus.READY_FOR_PICKUP, EnumSet.of(OrderStatus.DISPATCHED, OrderStatus.CANCELLED, OrderStatus.REFUNDED));
        map.put(OrderStatus.DISPATCHED, EnumSet.of(OrderStatus.OUT_FOR_DELIVERY));
        map.put(OrderStatus.OUT_FOR_DELIVERY, EnumSet.of(OrderStatus.DELIVERED));
        map.put(OrderStatus.DELIVERED, EnumSet.of(OrderStatus.REFUNDED));
        map.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
        map.put(OrderStatus.REFUNDED, EnumSet.noneOf(OrderStatus.class));
        return Map.copyOf(map);
    }
}
