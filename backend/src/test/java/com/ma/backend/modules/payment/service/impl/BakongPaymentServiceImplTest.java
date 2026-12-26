package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.common.exception.RateLimitExceededException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.service.OrderService;
import com.ma.backend.modules.payment.client.BakongApiClient;
import com.ma.backend.modules.payment.client.BakongTransactionCheckResult;
import com.ma.backend.modules.payment.client.PaymentMetadataRedactor;
import com.ma.backend.modules.payment.config.BakongProperties;
import com.ma.backend.modules.payment.dto.request.InitiateKhqrPaymentRequest;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.khqr.EmvKhqrPayloadGenerator;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.service.PaymentVerificationRateLimiter;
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
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BakongPaymentServiceImplTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;

    @Mock
    private PaymentStatusHistoryRepository paymentStatusHistoryRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private BakongApiClient bakongApiClient;

    @Mock
    private OrderService orderService;

    private BakongProperties properties;
    private BakongPaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        properties = new BakongProperties();
        properties.getKhqr().setMerchantAccountId("ma_atelier@bkrt");
        properties.getKhqr().setMerchantName("MA Atelier");
        properties.getKhqr().setMerchantCity("Phnom Penh");
        properties.getKhqr().setExpiryMinutes(15);

        paymentService = new BakongPaymentServiceImpl(
                orderRepository,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                userRepository,
                currentUserService,
                new EmvKhqrPayloadGenerator(),
                bakongApiClient,
                new PaymentMetadataRedactor(new ObjectMapper()),
                orderService,
                properties,
                new PaymentVerificationRateLimiter(0)
        );

        lenient().when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(inv -> {
                    PaymentTransaction tx = inv.getArgument(0);
                    if (tx.getId() == null) {
                        tx.setId(UUID.randomUUID());
                    }
                    return tx;
                });
        lenient().when(paymentStatusHistoryRepository.save(any(PaymentStatusHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(orderRepository.save(any(Order.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void initiateKhqrPaymentCreatesNewPendingPaymentAndSyncsOrder() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());

        InitiateKhqrPaymentRequest request = new InitiateKhqrPaymentRequest();
        request.setOrderId(orderId);

        KhqrPaymentResponse response = paymentService.initiateKhqrPayment(request);

        assertEquals(orderId, response.getOrderId());
        assertEquals(PaymentStatus.PENDING, response.getPaymentStatus());
        assertEquals(new BigDecimal("102.50"), response.getAmount());
        assertEquals("USD", response.getCurrency());
        assertNotNull(response.getQrPayload());
        assertEquals(32, response.getMd5().length());
        assertEquals(response.getQrPayload(), order.getKhqrString());
        assertEquals(response.getMd5(), order.getKhqrMd5());

        ArgumentCaptor<PaymentStatusHistory> historyCaptor = ArgumentCaptor.forClass(PaymentStatusHistory.class);
        verify(paymentStatusHistoryRepository).save(historyCaptor.capture());
        assertEquals("PENDING", historyCaptor.getValue().getToStatus());
        assertEquals("INITIATE", historyCaptor.getValue().getSource());
    }

    @Test
    void initiateKhqrPaymentReturnsExistingPendingPaymentIdempotently() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        PaymentTransaction existing = pendingTx(order, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(existing));

        InitiateKhqrPaymentRequest request = new InitiateKhqrPaymentRequest();
        request.setOrderId(orderId);

        KhqrPaymentResponse response = paymentService.initiateKhqrPayment(request);

        assertEquals(existing.getId(), response.getPaymentId());
        assertEquals(existing.getKhqrMd5(), response.getMd5());
        verify(paymentTransactionRepository, never()).save(any());
        verify(paymentStatusHistoryRepository, never()).save(any());
    }

    @Test
    void initiateKhqrPaymentEnforcesOwnershipStatusExpiryCurrencyAndActiveUser() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);

        InitiateKhqrPaymentRequest request = new InitiateKhqrPaymentRequest();
        request.setOrderId(orderId);

        when(currentUserService.getUserId()).thenReturn(customerId);
        User inactive = activeUser(customerId);
        inactive.setActive(false);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(inactive));
        assertThrows(UnauthorizedException.class, () -> paymentService.initiateKhqrPayment(request));

        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));

        Order otherOwnerOrder = pendingOrder(orderId, activeUser(UUID.randomUUID()), Instant.now().plusSeconds(600));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(otherOwnerOrder));
        assertThrows(ResourceNotFoundException.class, () -> paymentService.initiateKhqrPayment(request));

        Order paidOrder = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        paidOrder.setStatus(OrderStatus.PAID);
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        assertThrows(ConflictException.class, () -> paymentService.initiateKhqrPayment(request));

        Order expiredOrder = pendingOrder(orderId, customer, Instant.now().minusSeconds(60));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(expiredOrder));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of());
        assertThrows(ConflictException.class, () -> paymentService.initiateKhqrPayment(request));

        Order mismatchCurrencyOrder = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(mismatchCurrencyOrder));
        request.setCurrency("KHR");
        assertThrows(BadRequestException.class, () -> paymentService.initiateKhqrPayment(request));
    }

    @Test
    void verifyCustomerPaymentConfirmsPaidOrderOnMatchingAuthoritativeResult() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        PaymentTransaction tx = pendingTx(order, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-hash-001")).thenReturn(Optional.empty());
        when(bakongApiClient.checkTransactionByMd5(tx.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID,
                0,
                "Success",
                "tx-hash-001",
                "dara.sok@aclb",
                "ma_atelier@bkrt",
                "USD",
                new BigDecimal("102.50"),
                order.getOrderNumber(),
                1718000000000L,
                1718000002000L
        ));

        KhqrPaymentResponse response = paymentService.verifyCustomerPayment(orderId);

        assertEquals(PaymentStatus.PAID, response.getPaymentStatus());
        assertEquals(OrderStatus.PAID, response.getOrderStatus());
        assertEquals("tx-hash-001", response.getProviderTransactionId());
        assertTrue(tx.getRedactedProviderMetadata().contains("da***@aclb"));
        verify(orderService).markOrderPaid(eq(orderId), eq("tx-hash-001"), any());
    }

    @Test
    void verifyCustomerPaymentStaysPendingOnNotFoundAndMarksFailedOnProviderFailure() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        PaymentTransaction tx = pendingTx(order, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx));

        when(bakongApiClient.checkTransactionByMd5(tx.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.NOT_FOUND, 1, "Not found",
                null, null, null, null, null, null, null, null
        ));
        KhqrPaymentResponse pending = paymentService.verifyCustomerPayment(orderId);
        assertEquals(PaymentStatus.PENDING, pending.getPaymentStatus());
        verify(orderService, never()).markOrderPaid(any(), any(), any());

        when(bakongApiClient.checkTransactionByMd5(tx.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.FAILED, 3, "Transaction failed",
                null, null, null, null, null, null, null, null
        ));
        KhqrPaymentResponse failed = paymentService.verifyCustomerPayment(orderId);
        assertEquals(PaymentStatus.FAILED, failed.getPaymentStatus());
        verify(orderService, never()).markOrderPaid(any(), any(), any());
    }

    @Test
    void verifyCustomerPaymentRejectsAmountCurrencyMerchantMismatchAndReplay() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));

        // Amount mismatch
        PaymentTransaction tx1 = pendingTx(order, Instant.now().plusSeconds(600));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx1));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-1")).thenReturn(Optional.empty());
        when(bakongApiClient.checkTransactionByMd5(tx1.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID, 0, "Success", "tx-1",
                "dara@aclb", "ma_atelier@bkrt", "USD", new BigDecimal("10.00"), order.getOrderNumber(), 1L, 2L
        ));
        assertThrows(ConflictException.class, () -> paymentService.verifyCustomerPayment(orderId));
        assertEquals(PaymentStatus.FAILED, tx1.getStatus());

        // Currency mismatch
        PaymentTransaction tx2 = pendingTx(order, Instant.now().plusSeconds(600));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx2));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-2")).thenReturn(Optional.empty());
        when(bakongApiClient.checkTransactionByMd5(tx2.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID, 0, "Success", "tx-2",
                "dara@aclb", "ma_atelier@bkrt", "KHR", new BigDecimal("102.50"), order.getOrderNumber(), 1L, 2L
        ));
        assertThrows(ConflictException.class, () -> paymentService.verifyCustomerPayment(orderId));

        // Merchant mismatch
        PaymentTransaction tx3 = pendingTx(order, Instant.now().plusSeconds(600));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx3));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-3")).thenReturn(Optional.empty());
        when(bakongApiClient.checkTransactionByMd5(tx3.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID, 0, "Success", "tx-3",
                "dara@aclb", "attacker@bkrt", "USD", new BigDecimal("102.50"), order.getOrderNumber(), 1L, 2L
        ));
        assertThrows(ConflictException.class, () -> paymentService.verifyCustomerPayment(orderId));

        // Replayed provider transaction ID from another payment
        PaymentTransaction tx5 = pendingTx(order, Instant.now().plusSeconds(600));
        PaymentTransaction otherPayment = pendingTx(order, Instant.now().plusSeconds(600));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx5));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-replayed"))
                .thenReturn(Optional.of(otherPayment));
        when(bakongApiClient.checkTransactionByMd5(tx5.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID, 0, "Success", "tx-replayed",
                "dara@aclb", "ma_atelier@bkrt", "USD", new BigDecimal("102.50"), order.getOrderNumber(), 1L, 2L
        ));
        assertThrows(ConflictException.class, () -> paymentService.verifyCustomerPayment(orderId));
        verify(orderService, never()).markOrderPaid(any(), any(), any());
    }

    @Test
    void duplicateVerifyOnAlreadyPaidPaymentIsIdempotent() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        order.setStatus(OrderStatus.PAID);
        PaymentTransaction paidTx = pendingTx(order, Instant.now().plusSeconds(600));
        paidTx.setStatus(PaymentStatus.PAID);
        paidTx.setProviderTransactionId("tx-paid");

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(paidTx));

        KhqrPaymentResponse response = paymentService.verifyCustomerPayment(orderId);

        assertEquals(PaymentStatus.PAID, response.getPaymentStatus());
        verify(bakongApiClient, never()).checkTransactionByMd5(any());
        verify(orderService, never()).markOrderPaid(any(), any(), any());
    }

    @Test
    void pastDuePaymentExpiresOnlyAfterBakongSaysItWasNotPaid() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().minusSeconds(30));
        PaymentTransaction expiredTx = pendingTx(order, Instant.now().minusSeconds(30));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(expiredTx));

        when(bakongApiClient.checkTransactionByMd5(expiredTx.getKhqrMd5()))
                .thenThrow(new PaymentProviderException("Bakong down"))
                .thenReturn(new BakongTransactionCheckResult(
                        BakongTransactionCheckResult.Outcome.NOT_FOUND, 1, "Not found",
                        null, null, null, null, null, null, null, null
                ));

        assertEquals(PaymentStatus.PENDING, paymentService.getCustomerPaymentStatus(orderId).getPaymentStatus());
        assertThrows(PaymentProviderException.class, () -> paymentService.verifyCustomerPayment(orderId));
        assertEquals(PaymentStatus.PENDING, expiredTx.getStatus());

        KhqrPaymentResponse response = paymentService.verifyCustomerPayment(orderId);

        assertEquals(PaymentStatus.EXPIRED, response.getPaymentStatus());
        verify(orderService, never()).markOrderPaid(any(), any(), any());
    }

    @Test
    void withoutBakongTokenOrdersExpireWithoutAsking() {
        properties.getApi().setToken(" ");

        assertFalse(paymentService.confirmPaidBeforeExpiry(UUID.randomUUID()));
        verify(bakongApiClient, never()).checkTransactionByMd5(any());
    }

    @Test
    void adminReconcileVerifiesAuthoritativelyAndReturnsHistory() {
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(UUID.randomUUID());
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        PaymentTransaction tx = pendingTx(order, Instant.now().plusSeconds(600));

        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx));
        when(paymentTransactionRepository.findByProviderTransactionId("tx-admin-1")).thenReturn(Optional.empty());
        when(bakongApiClient.checkTransactionByMd5(tx.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.PAID, 0, "Success", "tx-admin-1",
                "dara@aclb", "ma_atelier@bkrt", "USD", new BigDecimal("102.50"), order.getOrderNumber(), 1L, 2L
        ));
        when(paymentStatusHistoryRepository.findByPaymentIdOrderByChangedAtDesc(tx.getId()))
                .thenReturn(List.of());

        AdminPaymentDetailResponse detail = paymentService.reconcileAdminPayment(orderId);

        assertEquals(PaymentStatus.PAID, detail.getPaymentStatus());
        assertEquals(OrderStatus.PAID, detail.getOrderStatus());
        assertTrue(detail.getRedactedProviderMetadata().contains("da***@aclb"));
        verify(orderService).markOrderPaid(eq(orderId), eq("tx-admin-1"), any());
    }

    @Test
    void rapidVerifyWithinCooldownRejectsBeforeCallingBakongApi() {
        BakongPaymentServiceImpl rateLimitedService = new BakongPaymentServiceImpl(
                orderRepository,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                userRepository,
                currentUserService,
                new EmvKhqrPayloadGenerator(),
                bakongApiClient,
                new PaymentMetadataRedactor(new ObjectMapper()),
                orderService,
                properties,
                new PaymentVerificationRateLimiter(5000)
        );

        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order order = pendingOrder(orderId, customer, Instant.now().plusSeconds(600));
        PaymentTransaction tx = pendingTx(order, Instant.now().plusSeconds(600));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(tx));
        when(bakongApiClient.checkTransactionByMd5(tx.getKhqrMd5())).thenReturn(new BakongTransactionCheckResult(
                BakongTransactionCheckResult.Outcome.NOT_FOUND, 1, "Not found",
                null, null, null, null, null, null, null, null
        ));

        rateLimitedService.verifyCustomerPayment(orderId);
        assertThrows(RateLimitExceededException.class, () -> rateLimitedService.verifyCustomerPayment(orderId));
        verify(bakongApiClient, org.mockito.Mockito.times(1)).checkTransactionByMd5(tx.getKhqrMd5());
    }

    @Test
    void khqrEndpointsRejectCodOrdersAndConfirmPaidBeforeExpiryReturnsFalseSafely() {
        properties.getApi().setToken("test-token");
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = activeUser(customerId);
        Order codOrder = pendingOrder(orderId, customer, null);
        codOrder.setStatus(OrderStatus.PROCESSING);
        codOrder.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(codOrder));

        InitiateKhqrPaymentRequest initiateRequest = new InitiateKhqrPaymentRequest();
        initiateRequest.setOrderId(orderId);

        assertThrows(BadRequestException.class, () -> paymentService.initiateKhqrPayment(initiateRequest));
        assertThrows(BadRequestException.class, () -> paymentService.getCustomerPaymentStatus(orderId));
        assertThrows(BadRequestException.class, () -> paymentService.verifyCustomerPayment(orderId));
        assertThrows(BadRequestException.class, () -> paymentService.reconcileAdminPayment(orderId));
        assertFalse(paymentService.confirmPaidBeforeExpiry(orderId));

        verify(bakongApiClient, never()).checkTransactionByMd5(any());
        verify(orderService, never()).markOrderPaid(any(), any(), any());
    }

    private User activeUser(UUID id) {
        User user = new User();
        user.setId(id);
        user.setEmail("customer@test.com");
        user.setRole(Role.ROLE_CUSTOMER);
        user.setActive(true);
        return user;
    }

    private Order pendingOrder(UUID orderId, User customer, Instant expiresAt) {
        Order order = new Order();
        order.setId(orderId);
        order.setOrderNumber("MA-TEST-1001");
        order.setCustomer(customer);
        order.setStatus(OrderStatus.PAYMENT_PENDING);
        order.setSubtotal(new BigDecimal("100.00"));
        order.setShippingFee(new BigDecimal("2.50"));
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setTotalAmount(new BigDecimal("102.50"));
        order.setPaymentMethod("BAKONG_KHQR");
        order.setPaymentCurrency("USD");
        order.setExchangeRate(new BigDecimal("4100.00"));
        order.setKhqrExpiresAt(expiresAt);
        return order;
    }

    private PaymentTransaction pendingTx(Order order, Instant expiresAt) {
        PaymentTransaction tx = new PaymentTransaction();
        tx.setId(UUID.randomUUID());
        tx.setOrder(order);
        tx.setProvider("BAKONG_KHQR");
        tx.setStatus(PaymentStatus.PENDING);
        tx.setAmount(order.getTotalAmount());
        tx.setCurrency(order.getPaymentCurrency());
        tx.setExchangeRate(order.getExchangeRate());
        tx.setMerchantAccountId("ma_atelier@bkrt");
        tx.setBillNumber(order.getOrderNumber());
        tx.setKhqrPayload("000201010212...");
        tx.setKhqrMd5(UUID.randomUUID().toString().replace("-", ""));
        tx.setExpiresAt(expiresAt);
        tx.setCreatedAt(Instant.now());
        return tx;
    }
}
