package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.modules.catalog.entity.Product;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.repository.OrderStatusHistoryRepository;
import com.ma.backend.modules.order.service.OrderStatusTransitionPolicy;
import com.ma.backend.modules.payment.config.RefundProperties;
import com.ma.backend.modules.payment.dto.request.AdminRefundRejectRequest;
import com.ma.backend.modules.payment.dto.request.AdminRefundReviewRequest;
import com.ma.backend.modules.payment.dto.request.CompleteRefundRequest;
import com.ma.backend.modules.payment.dto.request.CreateRefundRequest;
import com.ma.backend.modules.payment.dto.response.RefundResponse;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.entity.RefundRequest;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RefundServiceImplTest {

    @Mock
    private RefundRequestRepository refundRequestRepository;
    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderStatusHistoryRepository orderStatusHistoryRepository;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CurrentUserService currentUserService;

    private RefundProperties refundProperties;
    private RefundServiceImpl refundService;

    @BeforeEach
    void setUp() {
        refundProperties = new RefundProperties();
        refundProperties.setWindowDays(7);

        refundService = new RefundServiceImpl(
                refundRequestRepository,
                orderRepository,
                orderStatusHistoryRepository,
                paymentTransactionRepository,
                paymentStatusHistoryRepository,
                productVariantRepository,
                userRepository,
                new OrderStatusTransitionPolicy(),
                currentUserService,
                refundProperties
        );

        lenient().when(refundRequestRepository.save(any(RefundRequest.class)))
                .thenAnswer(inv -> {
                    RefundRequest rr = inv.getArgument(0);
                    if (rr.getId() == null) {
                        rr.setId(UUID.randomUUID());
                    }
                    return rr;
                });
        lenient().when(paymentTransactionRepository.save(any(PaymentTransaction.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentStatusHistoryRepository.save(any(PaymentStatusHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(orderRepository.save(any(Order.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(orderStatusHistoryRepository.save(any(OrderStatusHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(productVariantRepository.save(any(ProductVariant.class)))
                .thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void submitCustomerRefundRequestIsIdempotentAndEnforcesWindowAndStatus() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        ProductVariant variant = variant(UUID.randomUUID(), 3);
        Order paidOrder = paidOrder(orderId, customer, variant, 2);
        PaymentTransaction paidTx = paidTx(paidOrder, Instant.now().minus(1, ChronoUnit.DAYS));

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findByIdForUpdate(customerId)).thenReturn(Optional.of(customer));
        when(refundRequestRepository.findByCustomerIdAndIdempotencyKey(customerId, "ref-key-1"))
                .thenReturn(Optional.empty());
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        when(refundRequestRepository.existsByOrderIdAndStatusIn(eqActiveStatuses(), anyListOfStatuses()))
                .thenReturn(false);
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(paidTx));

        CreateRefundRequest request = new CreateRefundRequest();
        request.setReason("Wrong size ordered");
        request.setCustomerRefundAccount("dara@aclb");

        RefundResponse created = refundService.submitCustomerRefundRequest(orderId, request, "ref-key-1");
        assertEquals(RefundStatus.REQUESTED, created.getStatus());
        assertEquals(new BigDecimal("100.00"), created.getAmount());

        // Idempotent retry returns existing request without duplicate save
        RefundRequest existingEntity = new RefundRequest();
        existingEntity.setId(created.getRefundId());
        existingEntity.setOrder(paidOrder);
        existingEntity.setPaymentTransaction(paidTx);
        existingEntity.setCustomer(customer);
        existingEntity.setStatus(RefundStatus.REQUESTED);
        existingEntity.setAmount(paidOrder.getTotalAmount());
        existingEntity.setCurrency("USD");
        existingEntity.setReason("Wrong size ordered");
        when(refundRequestRepository.findByCustomerIdAndIdempotencyKey(customerId, "ref-key-1"))
                .thenReturn(Optional.of(existingEntity));

        RefundResponse retry = refundService.submitCustomerRefundRequest(orderId, request, "ref-key-1");
        assertEquals(created.getRefundId(), retry.getRefundId());
        verify(refundRequestRepository, times(1)).save(any(RefundRequest.class));

        // Expired refund window is rejected
        paidTx.setVerifiedAt(Instant.now().minus(10, ChronoUnit.DAYS));
        when(refundRequestRepository.findByCustomerIdAndIdempotencyKey(customerId, "ref-key-2"))
                .thenReturn(Optional.empty());
        assertThrows(BadRequestException.class,
                () -> refundService.submitCustomerRefundRequest(orderId, request, "ref-key-2"));

        // Unpaid order is rejected
        paidOrder.setStatus(OrderStatus.PAYMENT_PENDING);
        assertThrows(ConflictException.class,
                () -> refundService.submitCustomerRefundRequest(orderId, request, "ref-key-2"));
    }

    @Test
    void approveRejectAndCompleteRefundEnforceStateMachinePayoutUniquenessAndRestockOnce() {
        UUID adminId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID refundId = UUID.randomUUID();
        UUID variantId = UUID.randomUUID();

        User admin = user(adminId, Role.ROLE_ADMIN);
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        ProductVariant variant = variant(variantId, 3);
        Order paidOrder = paidOrder(orderId, customer, variant, 2);
        PaymentTransaction paidTx = paidTx(paidOrder, Instant.now());

        RefundRequest refund = new RefundRequest();
        refund.setId(refundId);
        refund.setOrder(paidOrder);
        refund.setPaymentTransaction(paidTx);
        refund.setCustomer(customer);
        refund.setStatus(RefundStatus.REQUESTED);
        refund.setAmount(paidOrder.getTotalAmount());
        refund.setCurrency("USD");
        refund.setReason("Item did not fit");

        when(currentUserService.getUserId()).thenReturn(adminId);
        when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
        when(refundRequestRepository.findById(refundId)).thenReturn(Optional.of(refund));
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(paidOrder));
        when(refundRequestRepository.findByIdForUpdate(refundId)).thenReturn(Optional.of(refund));
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(paidTx));

        // Cannot complete before approval
        CompleteRefundRequest earlyComplete = new CompleteRefundRequest();
        earlyComplete.setPayoutReference("BK-REF-001");
        earlyComplete.setRestockInventory(true);
        assertThrows(ConflictException.class, () -> refundService.completeRefund(refundId, earlyComplete));

        // Approve
        AdminRefundReviewRequest approveReq = new AdminRefundReviewRequest();
        approveReq.setNote("Approved for return");
        RefundResponse approved = refundService.approveRefund(refundId, approveReq);
        assertEquals(RefundStatus.APPROVED, approved.getStatus());

        // Rejecting duplicate payout reference bound to another refund fails
        RefundRequest otherRefund = new RefundRequest();
        otherRefund.setId(UUID.randomUUID());
        when(refundRequestRepository.findByPayoutReference("BK-REF-001")).thenReturn(Optional.of(otherRefund));
        assertThrows(ConflictException.class, () -> refundService.completeRefund(refundId, earlyComplete));

        // Complete with unique payout reference & restock
        when(refundRequestRepository.findByPayoutReference("BK-REF-001")).thenReturn(Optional.empty());
        when(productVariantRepository.findByIdForUpdate(variantId)).thenReturn(Optional.of(variant));

        RefundResponse completed = refundService.completeRefund(refundId, earlyComplete);
        assertEquals(RefundStatus.COMPLETED, completed.getStatus());
        assertEquals(OrderStatus.REFUNDED, paidOrder.getStatus());
        assertEquals(PaymentStatus.REFUNDED, paidTx.getStatus());
        assertEquals(5, variant.getStockQuantity());
        assertTrue(completed.isRestockInventory());
        assertNotNull(completed.getRestockedAt());

        // Idempotent retry with same payout reference returns COMPLETED without double restock
        RefundResponse idempotentRetry = refundService.completeRefund(refundId, earlyComplete);
        assertEquals(RefundStatus.COMPLETED, idempotentRetry.getStatus());
        assertEquals(5, variant.getStockQuantity());

        // Rejecting already completed refund fails
        AdminRefundRejectRequest rejectReq = new AdminRefundRejectRequest();
        rejectReq.setNote("Too late");
        assertThrows(ConflictException.class, () -> refundService.rejectRefund(refundId, rejectReq));
    }

    @Test
    void getCustomerOrderRefundEnforcesOwnership() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findById(customerId)).thenReturn(Optional.of(customer));
        when(orderRepository.findByIdAndCustomerId(orderId, customerId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class, () -> refundService.getCustomerOrderRefund(orderId));
        verify(refundRequestRepository, never()).findFirstByOrderIdOrderByCreatedAtDesc(any());
    }

    @Test
    void submitCustomerRefundRequestRejectsUndeliveredCodAndAllowsDeliveredCod() {
        UUID customerId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        User customer = user(customerId, Role.ROLE_CUSTOMER);
        ProductVariant variant = variant(UUID.randomUUID(), 3);
        Order codOrder = paidOrder(orderId, customer, variant, 2);
        codOrder.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        codOrder.setStatus(OrderStatus.PROCESSING);

        PaymentTransaction paidTx = paidTx(codOrder, null);

        when(currentUserService.getUserId()).thenReturn(customerId);
        when(userRepository.findByIdForUpdate(customerId)).thenReturn(Optional.of(customer));
        when(refundRequestRepository.findByCustomerIdAndIdempotencyKey(customerId, "cod-ref-1"))
                .thenReturn(Optional.empty());
        when(orderRepository.findByIdForUpdate(orderId)).thenReturn(Optional.of(codOrder));

        CreateRefundRequest request = new CreateRefundRequest();
        request.setReason("Defective item");

        assertThrows(ConflictException.class,
                () -> refundService.submitCustomerRefundRequest(orderId, request, "cod-ref-1"));

        codOrder.setStatus(OrderStatus.DELIVERED);
        codOrder.setDeliveredAt(Instant.now());
        when(refundRequestRepository.existsByOrderIdAndStatusIn(eqActiveStatuses(), anyListOfStatuses()))
                .thenReturn(false);
        when(paymentTransactionRepository.findByOrderIdForUpdate(orderId)).thenReturn(List.of(paidTx));

        RefundResponse created = refundService.submitCustomerRefundRequest(orderId, request, "cod-ref-1");
        assertEquals(RefundStatus.REQUESTED, created.getStatus());
        assertEquals(new BigDecimal("100.00"), created.getAmount());
    }

    @Test
    void completeDirectAdminRefundRejectsUndeliveredCodOrder() {
        User admin = user(UUID.randomUUID(), Role.ROLE_ADMIN);
        User customer = user(UUID.randomUUID(), Role.ROLE_CUSTOMER);
        ProductVariant variant = variant(UUID.randomUUID(), 3);
        Order codOrder = paidOrder(UUID.randomUUID(), customer, variant, 2);
        codOrder.setPaymentMethod(PaymentMethod.CASH_ON_DELIVERY.name());
        codOrder.setStatus(OrderStatus.PROCESSING);

        assertThrows(ConflictException.class,
                () -> refundService.completeDirectAdminRefund(codOrder, admin, "Try refund early"));
        verify(paymentTransactionRepository, never()).findByOrderIdForUpdate(any());
        verify(refundRequestRepository, never()).save(any());
    }

    private UUID eqActiveStatuses() {
        return org.mockito.ArgumentMatchers.any();
    }

    private List<RefundStatus> anyListOfStatuses() {
        return org.mockito.ArgumentMatchers.anyList();
    }

    private User user(UUID id, Role role) {
        User u = new User();
        u.setId(id);
        u.setEmail(role.name().toLowerCase() + "@test.com");
        u.setRole(role);
        u.setActive(true);
        return u;
    }

    private ProductVariant variant(UUID variantId, int stock) {
        Product product = new Product();
        product.setId(1);
        ProductVariant variant = new ProductVariant();
        variant.setId(variantId);
        variant.setProduct(product);
        variant.setSku("MA-REF-M");
        variant.setStockQuantity(stock);
        return variant;
    }

    private Order paidOrder(UUID orderId, User customer, ProductVariant variant, int qty) {
        Order order = new Order();
        order.setId(orderId);
        order.setOrderNumber("MA-REF-1001");
        order.setCustomer(customer);
        order.setStatus(OrderStatus.PAID);
        order.setSubtotal(new BigDecimal("100.00"));
        order.setShippingFee(BigDecimal.ZERO);
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setTotalAmount(new BigDecimal("100.00"));
        order.setPaymentCurrency("USD");

        OrderItem item = new OrderItem();
        item.setProduct(variant.getProduct());
        item.setVariant(variant);
        item.setQuantity(qty);
        item.setSnapshotUnitPrice(new BigDecimal("50.00"));
        order.addItem(item);
        return order;
    }

    private PaymentTransaction paidTx(Order order, Instant verifiedAt) {
        PaymentTransaction tx = new PaymentTransaction();
        tx.setId(UUID.randomUUID());
        tx.setOrder(order);
        tx.setStatus(PaymentStatus.PAID);
        tx.setAmount(order.getTotalAmount());
        tx.setCurrency("USD");
        tx.setVerifiedAt(verifiedAt);
        return tx;
    }
}
