package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.enums.ReservationStatus;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.order.dto.request.OrderActionNoteRequest;
import com.ma.backend.modules.order.dto.request.OrderFilterRequest;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.repository.OrderStatusHistoryRepository;
import com.ma.backend.modules.order.service.OrderStatusTransitionPolicy;
import com.ma.backend.modules.payment.config.RefundProperties;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.service.RefundService;
import com.ma.backend.modules.promotion.service.PromotionService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private PaymentStatusHistoryRepository paymentStatusHistoryRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private InventoryReservationService inventoryReservationService;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private RefundService refundService;

    @Mock
    private PromotionService promotionService;

    @Mock
    private ProductVariantRepository productVariantRepository;

    private ShippingPolicyProperties shippingPolicyProperties;
    private RefundProperties refundProperties;
    private OrderServiceImpl orderService;

    @BeforeEach
    void setUp() {
        shippingPolicyProperties = new ShippingPolicyProperties();
        refundProperties = new RefundProperties();
        orderService = new OrderServiceImpl(
                orderRepository,
                orderStatusHistoryRepository,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                userRepository,
                inventoryReservationService,
                new OrderStatusTransitionPolicy(),
                currentUserService,
                refundService,
                promotionService,
                shippingPolicyProperties,
                refundProperties,
                productVariantRepository
        );
    }

    @Test
    void customerOrderListAndDetailEnforceOwnership() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID otherOrderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        Order order = sampleOrder(orderId, customer, OrderStatus.PAYMENT_PENDING);

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 20), 1));
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.of(order));
        when(orderRepository.findByIdAndCustomerId(otherOrderId, customerId)).thenReturn(Optional.empty());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        Page<OrderSummaryResponse> page = orderService.getCustomerOrders(new OrderFilterRequest(), PageRequest.of(0, 20));
        assertEquals(1, page.getTotalElements());
        assertEquals(orderId, page.getContent().getFirst().getOrderId());

        OrderDetailResponse detail = orderService.getCustomerOrderDetail(orderId);
        assertEquals(orderId, detail.getOrderId());
        assertEquals("Cashmere Scarf", detail.getItems().getFirst().getTitle());

        assertThrows(ResourceNotFoundException.class, () -> orderService.getCustomerOrderDetail(otherOrderId));
    }

    @Test
    void customerCancelReleasesActiveReservationOnlyWhenPaymentPending() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        Order pendingOrder = sampleOrder(orderId, customer, OrderStatus.PAYMENT_PENDING);

        InventoryReservationSummary activeRes = new InventoryReservationSummary(
                UUID.randomUUID(), "res-key", orderId, UUID.randomUUID(), 2,
                ReservationStatus.ACTIVE, Instant.now().plusSeconds(600), null, null, null
        );

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(pendingOrder));
        when(inventoryReservationService.getReservationsByOrderId(orderId)).thenReturn(List.of(activeRes));
        PaymentTransaction pendingTx = new PaymentTransaction();
        pendingTx.setId(UUID.randomUUID());
        pendingTx.setOrder(pendingOrder);
        pendingTx.setStatus(PaymentStatus.PENDING);
        pendingTx.setExpiresAt(Instant.now().plusSeconds(300));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(pendingTx));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderActionNoteRequest note = new OrderActionNoteRequest();
        note.setNote("Changed my mind");
        OrderDetailResponse cancelled = orderService.cancelCustomerOrder(orderId, note);

        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        assertNull(cancelled.getEstimatedShipDate());
        assertNull(cancelled.getRefundEligibleUntil());
        assertEquals(7, cancelled.getRefundWindowDays());
        assertEquals(PaymentStatus.FAILED, pendingTx.getStatus());
        verify(inventoryReservationService).releaseByOrderId(orderId, "Changed my mind");
        ArgumentCaptor<PaymentStatusHistory> paymentHistoryCaptor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(paymentStatusHistoryRepository).save(paymentHistoryCaptor.capture());
        assertEquals("PENDING", paymentHistoryCaptor.getValue().getFromStatus());
        assertEquals("FAILED", paymentHistoryCaptor.getValue().getToStatus());
        assertEquals("CUSTOMER_CANCEL", paymentHistoryCaptor.getValue().getSource());
        ArgumentCaptor<OrderStatusHistory> historyCaptor = ArgumentCaptor.forClass(OrderStatusHistory.class);
        verify(orderStatusHistoryRepository).save(historyCaptor.capture());
        assertEquals("PAYMENT_PENDING", historyCaptor.getValue().getFromStatus());
        assertEquals("CANCELLED", historyCaptor.getValue().getToStatus());

        Order paidOrder = sampleOrder(orderId, customer, OrderStatus.PAID);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        assertThrows(ConflictException.class, () -> orderService.cancelCustomerOrder(orderId, note));
    }

    @Test
    void adminTransitionsRecordHistorySetTimestampsAndPreserveSnapshots() {
        UUID adminId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        Order order = sampleOrder(orderId, customer, OrderStatus.READY_FOR_PICKUP);

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse dispatched = orderService.markDispatched(orderId, null);
        assertEquals(OrderStatus.DISPATCHED, dispatched.getStatus());
        assertNotNull(dispatched.getDispatchedAt());
        assertEquals(new BigDecimal("100.00"), dispatched.getSubtotal());

        assertThrows(ConflictException.class, () -> orderService.markDispatched(orderId, null));
        verify(orderRepository, org.mockito.Mockito.times(1)).save(any(Order.class));

        orderService.markOutForDelivery(orderId, null);
        OrderDetailResponse delivered = orderService.markDelivered(orderId, null);
        assertEquals(OrderStatus.DELIVERED, delivered.getStatus());
        assertNotNull(delivered.getDeliveredAt());
    }

    @Test
    void adminCancelLeavesConsumedReservationsCommittedAndMarkPaidConsumesActiveOnes() {
        UUID adminId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        Order pendingOrder = sampleOrder(orderId, customer, OrderStatus.PAYMENT_PENDING);

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(pendingOrder));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse paid = orderService.markOrderPaid(orderId, "KHQR-TX-99", "Bakong confirmed");
        assertEquals(OrderStatus.PAID, paid.getStatus());
        assertEquals("KHQR-TX-99", paid.getPaymentTransactionId());
        verify(inventoryReservationService).consumeByOrderId(orderId);

        InventoryReservationSummary consumedRes = new InventoryReservationSummary(
                UUID.randomUUID(), "res-key", orderId, UUID.randomUUID(), 2,
                ReservationStatus.CONSUMED, Instant.now().plusSeconds(600), Instant.now(), null, null
        );
        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(inventoryReservationService.getReservationsByOrderId(orderId)).thenReturn(List.of(consumedRes));

        PaymentTransaction paidTx = new PaymentTransaction();
        paidTx.setId(UUID.randomUUID());
        paidTx.setOrder(pendingOrder);
        paidTx.setStatus(PaymentStatus.PAID);
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(paidTx));

        OrderDetailResponse cancelledPaid = orderService.cancelAdminOrder(orderId, null);
        assertEquals(OrderStatus.CANCELLED, cancelledPaid.getStatus());
        assertEquals(PaymentStatus.PAID, paidTx.getStatus());
        verify(paymentTransactionRepository, never()).save(any(PaymentTransaction.class));
        verify(inventoryReservationService, never()).releaseByOrderId(eq(orderId), any());
    }

    @Test
    void expireUnpaidOrderRejectsPaidOrderAndExpiresPendingOrderReservations() {
        UUID customerId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);

        UUID paidOrderId = UUID.randomUUID();
        Order paidOrder = sampleOrder(paidOrderId, customer, OrderStatus.PAID);
        when(orderRepository.findByIdForUpdate(paidOrderId)).thenReturn(Optional.of(paidOrder));

        assertThrows(ConflictException.class, () -> orderService.expireUnpaidOrder(paidOrderId, "Payment expired"));
        verify(orderRepository, never()).save(paidOrder);
        verify(inventoryReservationService, never()).expireByOrderId(eq(paidOrderId), any());

        UUID pendingOrderId = UUID.randomUUID();
        Order pendingOrder = sampleOrder(pendingOrderId, customer, OrderStatus.PAYMENT_PENDING);
        InventoryReservationSummary activeRes = new InventoryReservationSummary(
                UUID.randomUUID(), "res-key-2", pendingOrderId, UUID.randomUUID(), 2,
                ReservationStatus.ACTIVE, Instant.now().minusSeconds(60), null, null, null
        );
        when(orderRepository.findByIdForUpdate(pendingOrderId)).thenReturn(Optional.of(pendingOrder));
        when(inventoryReservationService.getReservationsByOrderId(pendingOrderId)).thenReturn(List.of(activeRes));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(pendingOrderId)).thenReturn(List.of());

        OrderDetailResponse expired = orderService.expireUnpaidOrder(pendingOrderId, "Payment expired");
        assertEquals(OrderStatus.CANCELLED, expired.getStatus());
        verify(inventoryReservationService).expireByOrderId(pendingOrderId, "Payment expired");
        verify(orderStatusHistoryRepository).save(any(OrderStatusHistory.class));

        UUID promoOrderId = UUID.randomUUID();
        Order promoPendingOrder = sampleOrder(promoOrderId, customer, OrderStatus.PAYMENT_PENDING);
        promoPendingOrder.setPromotionId(UUID.randomUUID());
        when(orderRepository.findByIdForUpdate(promoOrderId)).thenReturn(Optional.of(promoPendingOrder));
        when(inventoryReservationService.getReservationsByOrderId(promoOrderId)).thenReturn(List.of());
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(promoOrderId)).thenReturn(List.of());

        OrderDetailResponse expiredPromo = orderService.expireUnpaidOrder(promoOrderId, "Payment expired");
        assertEquals(OrderStatus.CANCELLED, expiredPromo.getStatus());
        verify(promotionService).releaseUsageForOrder(promoOrderId);
    }

    @Test
    void adminRefundOrderDelegatesToRefundServiceAndRecordsRefundedOrder() {
        UUID adminId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        Order paidOrder = sampleOrder(orderId, customer, OrderStatus.PAID);

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderActionNoteRequest request = new OrderActionNoteRequest();
        request.setNote("Damaged packaging");
        OrderDetailResponse refunded = orderService.refundOrder(orderId, request);

        assertEquals(OrderStatus.REFUNDED, refunded.getStatus());
        assertNull(refunded.getEstimatedShipDate());
        assertNull(refunded.getRefundEligibleUntil());
        verify(refundService).completeDirectAdminRefund(paidOrder, admin, "Damaged packaging");
        verify(orderStatusHistoryRepository).save(any(OrderStatusHistory.class));
    }

    @Test
    void customerOrderDetailExposesShipDateAndRefundWindowBasedOnPaymentTime() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        Order paidOrder = sampleOrder(orderId, customer, OrderStatus.PAID);
        paidOrder.setCreatedAt(Instant.parse("2026-12-16T03:00:00Z"));

        Instant paidTimestamp = Instant.parse("2026-12-17T03:00:00Z"); // Thu ICT -> Mon 2026-12-21
        OrderStatusHistory paidHistory = new OrderStatusHistory();
        paidHistory.setId(UUID.randomUUID());
        paidHistory.setOrder(paidOrder);
        paidHistory.setFromStatus("PAYMENT_PENDING");
        paidHistory.setToStatus("PAID");
        paidHistory.setChangedAt(paidTimestamp);

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.of(paidOrder));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of(paidHistory));

        OrderDetailResponse detail = orderService.getCustomerOrderDetail(orderId);
        assertEquals(LocalDate.of(2026, 12, 21), detail.getEstimatedShipDate());
        assertEquals(7, detail.getRefundWindowDays());
        assertEquals(paidTimestamp.plus(refundProperties.windowDuration()), detail.getRefundEligibleUntil());

        Order pendingOrder = sampleOrder(orderId, customer, OrderStatus.PAYMENT_PENDING);
        pendingOrder.setCreatedAt(Instant.parse("2026-12-16T03:00:00Z"));
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.of(pendingOrder));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse pendingDetail = orderService.getCustomerOrderDetail(orderId);
        assertEquals(LocalDate.of(2026, 12, 18), pendingDetail.getEstimatedShipDate());
        assertEquals(7, pendingDetail.getRefundWindowDays());
        assertNull(pendingDetail.getRefundEligibleUntil());
    }

    @Test
    void markDeliveredSettlesPendingCodPaymentAndSetsOrderPaymentTransactionId() {
        UUID adminId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        Order codOrder = sampleOrder(orderId, customer, OrderStatus.OUT_FOR_DELIVERY);
        codOrder.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());

        PaymentTransaction codTx = new PaymentTransaction();
        codTx.setId(UUID.randomUUID());
        codTx.setOrder(codOrder);
        codTx.setProvider(PaymentMethod.CASH_ON_DELIVERY.name());
        codTx.setStatus(PaymentStatus.PENDING);

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(codOrder));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(codTx));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse delivered = orderService.markDelivered(orderId, null);

        assertEquals(OrderStatus.DELIVERED, delivered.getStatus());
        assertNotNull(delivered.getDeliveredAt());
        assertEquals("COD-" + codOrder.getOrderNumber(), delivered.getPaymentTransactionId());
        assertEquals(PaymentStatus.PAID, codTx.getStatus());
        assertEquals("COD-" + codOrder.getOrderNumber(), codTx.getProviderTransactionId());
        assertNotNull(codTx.getVerifiedAt());

        ArgumentCaptor<PaymentStatusHistory> paymentHistoryCaptor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(paymentStatusHistoryRepository).save(paymentHistoryCaptor.capture());
        assertEquals("PENDING", paymentHistoryCaptor.getValue().getFromStatus());
        assertEquals("PAID", paymentHistoryCaptor.getValue().getToStatus());
        assertEquals("COD_DELIVERED", paymentHistoryCaptor.getValue().getSource());
    }

    @Test
    void customerCancelAllowsCodInProcessingRestocksVariantsCancelsCodPaymentAndRejectsReadyForPickup() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        Order processingCod = sampleOrder(orderId, customer, OrderStatus.PROCESSING);
        processingCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        processingCod.setPromotionId(UUID.randomUUID());
        ProductVariant variant = processingCod.getItems().getFirst().getVariant();
        variant.setStockQuantity(3);

        PaymentTransaction codTx = new PaymentTransaction();
        codTx.setId(UUID.randomUUID());
        codTx.setOrder(processingCod);
        codTx.setProvider(PaymentMethod.CASH_ON_DELIVERY.name());
        codTx.setStatus(PaymentStatus.PENDING);

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(processingCod));
        when(productVariantRepository.findByIdForUpdate(variant.getId())).thenReturn(Optional.of(variant));
        when(productVariantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(codTx));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderActionNoteRequest note = new OrderActionNoteRequest();
        note.setNote("Need to change address");
        OrderDetailResponse cancelled = orderService.cancelCustomerOrder(orderId, note);

        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        assertEquals(5, variant.getStockQuantity());
        assertEquals(PaymentStatus.FAILED, codTx.getStatus());
        verify(promotionService).releaseUsageForOrder(orderId);
        verify(inventoryReservationService, never()).releaseByOrderId(any(), any());

        Order readyCod = sampleOrder(orderId, customer, OrderStatus.READY_FOR_PICKUP);
        readyCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(readyCod));
        assertThrows(ConflictException.class, () -> orderService.cancelCustomerOrder(orderId, note));
    }

    @Test
    void adminCancelOnUnshippedCodRestocksVariantsAndFailsPendingCodPayment() {
        UUID adminId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        Order readyCod = sampleOrder(orderId, customer, OrderStatus.READY_FOR_PICKUP);
        readyCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        ProductVariant variant = readyCod.getItems().getFirst().getVariant();
        variant.setStockQuantity(4);

        PaymentTransaction codTx = new PaymentTransaction();
        codTx.setId(UUID.randomUUID());
        codTx.setOrder(readyCod);
        codTx.setProvider(PaymentMethod.CASH_ON_DELIVERY.name());
        codTx.setStatus(PaymentStatus.PENDING);

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(readyCod));
        when(productVariantRepository.findByIdForUpdate(variant.getId())).thenReturn(Optional.of(variant));
        when(productVariantRepository.save(any(ProductVariant.class))).thenAnswer(inv -> inv.getArgument(0));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(codTx));
        when(paymentTransactionRepository.save(any(PaymentTransaction.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse cancelled = orderService.cancelAdminOrder(orderId, null);

        assertEquals(OrderStatus.CANCELLED, cancelled.getStatus());
        assertEquals(6, variant.getStockQuantity());
        assertEquals(PaymentStatus.FAILED, codTx.getStatus());
        verify(inventoryReservationService, never()).releaseByOrderId(any(), any());
    }

    @Test
    void adminRefundRejectsUnpaidCodOrder() {
        UUID adminId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        Order processingCod = sampleOrder(orderId, customer, OrderStatus.PROCESSING);
        processingCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(processingCod));

        assertThrows(ConflictException.class, () -> orderService.refundOrder(orderId, null));
        verify(refundService, never()).completeDirectAdminRefund(any(), any(), any());
    }

    @Test
    void customerOrderDetailExposesRefundWindowForCodOnlyWhenDelivered() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);

        Order processingCod = sampleOrder(orderId, customer, OrderStatus.PROCESSING);
        processingCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        processingCod.setCreatedAt(Instant.parse("2026-12-16T03:00:00Z"));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.of(processingCod));
        when(orderStatusHistoryRepository.findByOrderIdOrderByChangedAtDesc(orderId)).thenReturn(List.of());

        OrderDetailResponse processingDetail = orderService.getCustomerOrderDetail(orderId);
        assertNull(processingDetail.getRefundEligibleUntil());

        Instant deliveredAt = Instant.parse("2026-12-18T05:00:00Z");
        Order deliveredCod = sampleOrder(orderId, customer, OrderStatus.DELIVERED);
        deliveredCod.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        deliveredCod.setCreatedAt(Instant.parse("2026-12-16T03:00:00Z"));
        deliveredCod.setDeliveredAt(deliveredAt);
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.of(deliveredCod));

        OrderDetailResponse deliveredDetail = orderService.getCustomerOrderDetail(orderId);
        assertEquals(deliveredAt.plus(refundProperties.windowDuration()), deliveredDetail.getRefundEligibleUntil());
    }

    private User user(UUID id, Role role) {
        User u = new User();
        u.setId(id);
        u.setEmail(role.name().toLowerCase() + "@test.com");
        u.setRole(role);
        u.setActive(true);
        return u;
    }

    private Order sampleOrder(UUID orderId, User customer, OrderStatus status) {
        Order order = new Order();
        order.setId(orderId);
        order.setOrderNumber("MA-TESTORDER01");
        order.setCustomer(customer);
        order.setStatus(status);
        order.setSubtotal(new BigDecimal("100.00"));
        order.setShippingFee(new BigDecimal("0.00"));
        order.setDiscountAmount(new BigDecimal("0.00"));
        order.setTotalAmount(new BigDecimal("100.00"));
        order.setRecipientName("Sok Dara");
        order.setRecipientPhone("+85512345678");
        order.setShippingStreet("Street 271");
        order.setShippingCity("Phnom Penh");
        order.setShippingCountry("Cambodia");

        Product product = new Product();
        product.setId(10);
        ProductVariant variant = new ProductVariant();
        variant.setId(UUID.randomUUID());
        variant.setSku("MA-SCARF-M");

        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setVariant(variant);
        item.setSnapshotTitle("Cashmere Scarf");
        item.setSnapshotBrand("MA");
        item.setSnapshotColor("Noir");
        item.setSnapshotSize("M");
        item.setSnapshotUnitPrice(new BigDecimal("50.00"));
        item.setQuantity(2);
        order.addItem(item);
        return order;
    }
}
