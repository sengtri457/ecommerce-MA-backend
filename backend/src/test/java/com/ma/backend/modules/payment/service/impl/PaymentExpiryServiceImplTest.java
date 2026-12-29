package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.service.OrderService;
import com.ma.backend.modules.payment.config.PaymentExpiryProperties;
import com.ma.backend.modules.payment.dto.PaymentExpiryRunSummary;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentExpiryServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private PaymentStatusHistoryRepository paymentStatusHistoryRepository;

    @Mock
    private OrderService orderService;

    @Mock
    private BakongPaymentService bakongPaymentService;

    @Mock
    private InventoryReservationService inventoryReservationService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private PaymentExpiryProperties properties;
    private PaymentExpiryServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new PaymentExpiryProperties();
        properties.setGraceSeconds(0);
        properties.setBatchSize(50);
        properties.setMaxRetries(3);
        properties.setRetryBackoffMs(0L);

        lenient().when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        lenient().when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentStatusHistoryRepository.save(any(PaymentStatusHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        service = new PaymentExpiryServiceImpl(
                orderRepository,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                orderService,
                bakongPaymentService,
                inventoryReservationService,
                properties,
                transactionManager
        );
    }

    @Test
    void expiresOverduePendingOrderPaymentAndSweepsOrphans() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        UUID orderId = UUID.randomUUID();
        Order order = pendingOrder(orderId, now.minusSeconds(120));
        PaymentTransaction pendingTx = payment(order, PaymentStatus.PENDING);

        when(orderRepository.findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(now), any(Pageable.class)))
                .thenReturn(List.of(orderId));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(pendingTx));
        when(inventoryReservationService.expireOverdueOrphanReservations(now)).thenReturn(2);

        PaymentExpiryRunSummary summary = service.processExpiredOrders(now);

        assertEquals(1, summary.candidatesScanned());
        assertEquals(1, summary.ordersExpired());
        assertEquals(0, summary.ordersSkipped());
        assertEquals(0, summary.ordersFailed());
        assertEquals(2, summary.orphanReservationsExpired());
        assertEquals(PaymentStatus.EXPIRED, pendingTx.getStatus());

        ArgumentCaptor<PaymentStatusHistory> historyCaptor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(paymentStatusHistoryRepository).save(historyCaptor.capture());
        assertEquals("PENDING", historyCaptor.getValue().getFromStatus());
        assertEquals("EXPIRED", historyCaptor.getValue().getToStatus());
        assertEquals("EXPIRY_WORKER", historyCaptor.getValue().getSource());

        verify(orderService).expireUnpaidOrder(eq(orderId), any());
    }

    @Test
    void graceWindowAppliesToBothExpiredOrdersAndOrphanSweep() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        Instant expectedCutoff = now.minusSeconds(30);
        properties.setGraceSeconds(30);

        when(orderRepository.findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(expectedCutoff), any(Pageable.class)))
                .thenReturn(List.of());
        when(inventoryReservationService.expireOverdueOrphanReservations(expectedCutoff)).thenReturn(1);

        PaymentExpiryRunSummary summary = service.processExpiredOrders(now);

        assertEquals(1, summary.orphanReservationsExpired());
        verify(orderRepository).findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(expectedCutoff), any(Pageable.class));
        verify(inventoryReservationService).expireOverdueOrphanReservations(expectedCutoff);
    }

    @Test
    void skipsPaidCancelledNonExpiredAndPaidPaymentOrders() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        UUID paidOrderId = UUID.randomUUID();
        UUID futureOrderId = UUID.randomUUID();
        UUID paidPaymentOrderId = UUID.randomUUID();

        Order paidOrder = pendingOrder(paidOrderId, now.minusSeconds(120));
        paidOrder.setStatus(OrderStatus.PAID);

        Order futureOrder = pendingOrder(futureOrderId, now.plusSeconds(300));

        Order orderWithPaidPayment = pendingOrder(paidPaymentOrderId, now.minusSeconds(120));
        PaymentTransaction paidTx = payment(orderWithPaidPayment, PaymentStatus.PAID);

        when(orderRepository.findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(now), any(Pageable.class)))
                .thenReturn(List.of(paidOrderId, futureOrderId, paidPaymentOrderId));
        when(orderRepository.findByIdForUpdate(paidOrderId)).thenReturn(Optional.of(paidOrder));
        when(orderRepository.findByIdForUpdate(futureOrderId)).thenReturn(Optional.of(futureOrder));
        when(orderRepository.findByIdForUpdate(paidPaymentOrderId)).thenReturn(Optional.of(orderWithPaidPayment));
        when(paymentTransactionRepository.findByOrderIdForUpdate(paidPaymentOrderId)).thenReturn(List.of(paidTx));

        PaymentExpiryRunSummary summary = service.processExpiredOrders(now);

        assertEquals(3, summary.candidatesScanned());
        assertEquals(0, summary.ordersExpired());
        assertEquals(3, summary.ordersSkipped());
        assertEquals(0, summary.ordersFailed());
        verify(orderService, never()).expireUnpaidOrder(any(), any());
    }

    @Test
    void retriesTransientLockFailuresAndIsolatesPersistentFailures() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        UUID flakyOrderId = UUID.randomUUID();
        UUID failingOrderId = UUID.randomUUID();
        Order flakyOrder = pendingOrder(flakyOrderId, now.minusSeconds(120));
        Order failingOrder = pendingOrder(failingOrderId, now.minusSeconds(120));

        when(orderRepository.findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(now), any(Pageable.class)))
                .thenReturn(List.of(flakyOrderId, failingOrderId));
        when(orderRepository.findByIdForUpdate(flakyOrderId))
                .thenThrow(new CannotAcquireLockException("lock contention"))
                .thenReturn(Optional.of(flakyOrder));
        when(paymentTransactionRepository.findByOrderIdForUpdate(flakyOrderId)).thenReturn(List.of());

        when(orderRepository.findByIdForUpdate(failingOrderId))
                .thenThrow(new CannotAcquireLockException("persistent lock failure"));

        PaymentExpiryRunSummary summary = service.processExpiredOrders(now);

        assertEquals(2, summary.candidatesScanned());
        assertEquals(1, summary.ordersExpired());
        assertEquals(1, summary.ordersFailed());
        verify(orderRepository, times(2)).findByIdForUpdate(flakyOrderId);
        verify(orderRepository, times(3)).findByIdForUpdate(failingOrderId);
        verify(orderService).expireUnpaidOrder(eq(flakyOrderId), any());
    }

    @Test
    void outageStopsAskingAfterThreeFailuresButOrdersWithoutPaymentStillExpire() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        List<UUID> ids = java.util.stream.Stream.generate(UUID::randomUUID).limit(6).toList();
        UUID neverOpenedPayment = ids.getLast();
        when(orderRepository.findExpiredPendingOrderIds(eq(OrderStatus.PAYMENT_PENDING), eq(now), any(Pageable.class)))
                .thenReturn(ids);
        for (UUID id : ids) {
            Order order = pendingOrder(id, now.minusSeconds(120));
            when(orderRepository.findByIdForUpdate(id)).thenReturn(Optional.of(order));
            when(paymentTransactionRepository.findByOrderIdForUpdate(id)).thenReturn(
                    id.equals(neverOpenedPayment) ? List.of() : List.of(payment(order, PaymentStatus.PENDING)));
        }
        when(bakongPaymentService.confirmPaidBeforeExpiry(any())).thenThrow(new PaymentProviderException("Bakong down"));

        PaymentExpiryRunSummary summary = service.processExpiredOrders(now);

        assertEquals(1, summary.ordersExpired());
        assertEquals(5, summary.ordersSkipped());
        verify(bakongPaymentService, times(3)).confirmPaidBeforeExpiry(any());
        verify(orderService, times(1)).expireUnpaidOrder(any(), any());
        verify(orderService).expireUnpaidOrder(eq(neverOpenedPayment), any());
    }

    @Test
    void asksAboutOldQrsOfCashOrdersUntilBakongKeepsFailing() {
        Instant now = Instant.parse("2026-12-14T10:30:00Z");
        List<UUID> ids = java.util.stream.Stream.generate(UUID::randomUUID).limit(5).toList();
        when(paymentTransactionRepository.findOrderIdsWithExpiredQr(
                eq(PaymentTransaction.SWITCHED_TO_CASH), eq(now), any(Pageable.class))).thenReturn(ids);
        doThrow(new PaymentProviderException("Bakong down"))
                .when(bakongPaymentService).settleQrAfterSwitchToCash(any());

        service.processExpiredOrders(now);

        verify(bakongPaymentService, times(3)).settleQrAfterSwitchToCash(any());
    }

    private Order pendingOrder(UUID orderId, Instant expiresAt) {
        Order order = new Order();
        order.setId(orderId);
        order.setOrderNumber("MA-EXP-1");
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.setTotalAmount(new BigDecimal("50.00"));
        order.setKhqrExpiresAt(expiresAt);
        return order;
    }

    private PaymentTransaction payment(Order order, PaymentStatus status) {
        PaymentTransaction tx = new PaymentTransaction();
        tx.setId(UUID.randomUUID());
        tx.setOrder(order);
        tx.setStatus(status);
        return tx;
    }
}
