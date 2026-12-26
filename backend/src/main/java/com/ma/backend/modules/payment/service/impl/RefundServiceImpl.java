package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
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
import com.ma.backend.modules.payment.dto.request.RefundFilterRequest;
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
import com.ma.backend.modules.payment.service.RefundService;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RefundServiceImpl implements RefundService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 100;
    private static final Set<OrderStatus> ELIGIBLE_CUSTOMER_REFUND_STATUSES = EnumSet.of(
            OrderStatus.PAID,
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.DELIVERED
    );
    private static final Set<OrderStatus> UNSHIPPED_RESTOCK_STATUSES = EnumSet.of(
            OrderStatus.PAID,
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP
    );

    private final RefundRequestRepository refundRequestRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    private final ProductVariantRepository productVariantRepository;
    private final UserRepository userRepository;
    private final OrderStatusTransitionPolicy orderStatusTransitionPolicy;
    private final CurrentUserService currentUserService;
    private final RefundProperties refundProperties;

    @Override
    @Transactional
    public RefundResponse submitCustomerRefundRequest(
            UUID orderId,
            CreateRefundRequest request,
            String headerIdempotencyKey
    ) {
        if (orderId == null || request == null || !StringUtils.hasText(request.getReason())) {
            throw new BadRequestException("Order ID and refund reason are required.");
        }

        String idempotencyKey = resolveIdempotencyKey(headerIdempotencyKey, request.getIdempotencyKey());
        UUID customerId = currentUserService.getUserId();

        // Serialize per-customer idempotent submissions before locking order rows.
        User customer = userRepository.findByIdForUpdate(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(customer);

        Optional<RefundRequest> existingByKey =
                refundRequestRepository.findByCustomerIdAndIdempotencyKey(customerId, idempotencyKey);
        if (existingByKey.isPresent()) {
            RefundRequest existing = existingByKey.get();
            if (!existing.getOrder().getId().equals(orderId)) {
                throw new ConflictException("Idempotency key is already bound to a different order.");
            }
            return toResponse(existing);
        }

        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (!order.getCustomer().getId().equals(customerId)) {
            throw new ResourceNotFoundException("Order not found.");
        }
        if (!ELIGIBLE_CUSTOMER_REFUND_STATUSES.contains(order.getStatus())) {
            throw new ConflictException("Order status " + order.getStatus() + " is not eligible for a refund request.");
        }
        if (PaymentMethod.CASH_ON_DELIVERY.name().equalsIgnoreCase(order.getPaymentMethod())
                && order.getStatus() != OrderStatus.DELIVERED) {
            throw new ConflictException(
                    "Cash on Delivery orders are only eligible for a refund after delivery."
            );
        }
        if (refundRequestRepository.existsByOrderIdAndStatusIn(
                orderId, List.of(RefundStatus.REQUESTED, RefundStatus.APPROVED))) {
            throw new ConflictException("An active refund request already exists for this order.");
        }

        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        PaymentTransaction paidTx = lockedPayments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .findFirst()
                .orElseThrow(() -> new ConflictException("No confirmed paid transaction found for this order."));

        Instant anchor = paidTx.getVerifiedAt() != null
                ? paidTx.getVerifiedAt()
                : (order.getDeliveredAt() != null ? order.getDeliveredAt() : order.getCreatedAt());
        if (anchor != null && Instant.now().isAfter(anchor.plus(refundProperties.windowDuration()))) {
            throw new BadRequestException("Order is outside the allowed refund window.");
        }

        RefundRequest created = new RefundRequest();
        created.setOrder(order);
        created.setPaymentTransaction(paidTx);
        created.setCustomer(customer);
        created.setStatus(RefundStatus.REQUESTED);
        created.setAmount(order.getTotalAmount());
        created.setCurrency(order.getPaymentCurrency());
        created.setReason(request.getReason().trim());
        created.setCustomerRefundAccount(normalizeNullable(request.getCustomerRefundAccount()));
        created.setIdempotencyKey(idempotencyKey);

        RefundRequest saved = refundRequestRepository.save(created);
        return toResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public RefundResponse getCustomerOrderRefund(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        User customer = loadActiveCurrentUser();
        orderRepository.findByIdAndCustomerId(orderId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        RefundRequest refund = refundRequestRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found for order."));
        return toResponse(refund);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RefundResponse> getCustomerRefunds(RefundStatus status, Pageable pageable) {
        User customer = loadActiveCurrentUser();
        Page<RefundRequest> page = status == null
                ? refundRequestRepository.findByCustomerId(customer.getId(), pageable)
                : refundRequestRepository.findByCustomerIdAndStatus(customer.getId(), status, pageable);
        return page.map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<RefundResponse> getAdminRefunds(RefundFilterRequest filter, Pageable pageable) {
        Specification<RefundRequest> spec = buildFilterSpecification(filter);
        return refundRequestRepository.findAll(spec, pageable).map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public RefundResponse getAdminRefundDetail(UUID refundId) {
        if (refundId == null) {
            throw new BadRequestException("Refund ID is required.");
        }
        RefundRequest refund = refundRequestRepository.findById(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found."));
        return toResponse(refund);
    }

    @Override
    @Transactional
    public RefundResponse approveRefund(UUID refundId, AdminRefundReviewRequest request) {
        if (refundId == null) {
            throw new BadRequestException("Refund ID is required.");
        }
        User admin = loadActiveCurrentUser();
        UUID orderId = resolveOrderIdForRefund(refundId);

        orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        RefundRequest refund = refundRequestRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found."));

        if (refund.getStatus() != RefundStatus.REQUESTED) {
            throw new ConflictException("Only REQUESTED refunds can be approved.");
        }

        refund.setStatus(RefundStatus.APPROVED);
        refund.setReviewedBy(admin);
        refund.setReviewedAt(Instant.now());
        if (request != null && StringUtils.hasText(request.getNote())) {
            refund.setReviewNote(request.getNote().trim());
        }
        return toResponse(refundRequestRepository.save(refund));
    }

    @Override
    @Transactional
    public RefundResponse rejectRefund(UUID refundId, AdminRefundRejectRequest request) {
        if (refundId == null || request == null || !StringUtils.hasText(request.getNote())) {
            throw new BadRequestException("Refund ID and rejection note are required.");
        }
        User admin = loadActiveCurrentUser();
        UUID orderId = resolveOrderIdForRefund(refundId);

        orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        RefundRequest refund = refundRequestRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found."));

        if (refund.getStatus() != RefundStatus.REQUESTED && refund.getStatus() != RefundStatus.APPROVED) {
            throw new ConflictException("Only active refund requests can be rejected.");
        }

        refund.setStatus(RefundStatus.REJECTED);
        refund.setReviewedBy(admin);
        refund.setReviewedAt(Instant.now());
        refund.setReviewNote(request.getNote().trim());
        return toResponse(refundRequestRepository.save(refund));
    }

    @Override
    @Transactional
    public RefundResponse completeRefund(UUID refundId, CompleteRefundRequest request) {
        if (refundId == null || request == null || !StringUtils.hasText(request.getPayoutReference())) {
            throw new BadRequestException("Refund ID and payout reference are required.");
        }

        User admin = loadActiveCurrentUser();
        String payoutRef = request.getPayoutReference().trim();
        UUID orderId = resolveOrderIdForRefund(refundId);

        // Lock in canonical order: orders -> payment_transactions -> refund_requests.
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        RefundRequest refund = refundRequestRepository.findByIdForUpdate(refundId)
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found."));

        if (refund.getStatus() == RefundStatus.COMPLETED) {
            if (payoutRef.equals(refund.getPayoutReference())) {
                return toResponse(refund);
            }
            throw new ConflictException("Refund request is already completed with a different payout reference.");
        }
        if (refund.getStatus() != RefundStatus.APPROVED) {
            throw new ConflictException("Only APPROVED refund requests can be completed.");
        }

        Optional<RefundRequest> existingByPayout = refundRequestRepository.findByPayoutReference(payoutRef);
        if (existingByPayout.isPresent() && !existingByPayout.get().getId().equals(refundId)) {
            throw new ConflictException("Payout reference is already assigned to another refund.");
        }

        OrderStatus previousOrderStatus = order.getStatus();
        orderStatusTransitionPolicy.assertCanTransition(previousOrderStatus, OrderStatus.REFUNDED);

        Instant now = Instant.now();
        String note = StringUtils.hasText(request.getNote())
                ? request.getNote().trim()
                : "Refund settled (" + payoutRef + ")";

        markPaidTransactionRefunded(lockedPayments, "ADMIN_REFUND", note);

        boolean shouldRestock = request.getRestockInventory() != null
                ? request.getRestockInventory()
                : UNSHIPPED_RESTOCK_STATUSES.contains(previousOrderStatus);
        if (shouldRestock && refund.getRestockedAt() == null) {
            restockOrderItems(order);
            refund.setRestockInventory(true);
            refund.setRestockedAt(now);
        }

        order.setStatus(OrderStatus.REFUNDED);
        orderRepository.save(order);
        recordOrderHistory(order, previousOrderStatus, OrderStatus.REFUNDED, admin, note);

        refund.setStatus(RefundStatus.COMPLETED);
        refund.setPayoutReference(payoutRef);
        refund.setCompletedAt(now);
        refund.setReviewedBy(admin);
        refund.setReviewedAt(now);
        if (StringUtils.hasText(request.getNote())) {
            refund.setReviewNote(request.getNote().trim());
        }
        return toResponse(refundRequestRepository.save(refund));
    }

    @Override
    @Transactional
    public void completeDirectAdminRefund(Order lockedOrder, User admin, String note) {
        if (lockedOrder == null) {
            throw new BadRequestException("Order is required for refund.");
        }
        if (PaymentMethod.CASH_ON_DELIVERY.name().equalsIgnoreCase(lockedOrder.getPaymentMethod())
                && lockedOrder.getStatus() != OrderStatus.DELIVERED) {
            throw new ConflictException(
                    "Cash on Delivery orders cannot be refunded before delivery; cancel the order instead."
            );
        }

        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(lockedOrder.getId());
        List<RefundRequest> lockedRefunds = refundRequestRepository.findByOrderIdForUpdate(lockedOrder.getId());

        String effectiveNote = StringUtils.hasText(note) ? note.trim() : "Order refunded";
        Instant now = Instant.now();

        PaymentTransaction paidTx = markPaidTransactionRefunded(lockedPayments, "ADMIN_DIRECT_REFUND", effectiveNote);
        if (paidTx == null) {
            paidTx = lockedPayments.stream()
                    .filter(p -> p.getStatus() == PaymentStatus.REFUNDED)
                    .findFirst()
                    .orElse(null);
        }

        RefundRequest target = lockedRefunds.stream()
                .filter(r -> r.getStatus() == RefundStatus.APPROVED || r.getStatus() == RefundStatus.REQUESTED)
                .findFirst()
                .orElseGet(() -> {
                    RefundRequest created = new RefundRequest();
                    created.setOrder(lockedOrder);
                    created.setCustomer(lockedOrder.getCustomer());
                    created.setAmount(lockedOrder.getTotalAmount());
                    created.setCurrency(lockedOrder.getPaymentCurrency());
                    created.setReason(effectiveNote);
                    return created;
                });

        if (target.getPaymentTransaction() == null && paidTx != null) {
            target.setPaymentTransaction(paidTx);
        }

        if (UNSHIPPED_RESTOCK_STATUSES.contains(lockedOrder.getStatus()) && target.getRestockedAt() == null) {
            restockOrderItems(lockedOrder);
            target.setRestockInventory(true);
            target.setRestockedAt(now);
        }

        if (!StringUtils.hasText(target.getPayoutReference())) {
            target.setPayoutReference("ADMIN-DIRECT-" + lockedOrder.getOrderNumber());
        }
        target.setStatus(RefundStatus.COMPLETED);
        target.setReviewedBy(admin);
        target.setReviewedAt(now);
        target.setReviewNote(effectiveNote);
        target.setCompletedAt(now);
        refundRequestRepository.save(target);
    }

    private PaymentTransaction markPaidTransactionRefunded(
            List<PaymentTransaction> lockedPayments,
            String source,
            String note
    ) {
        PaymentTransaction paidTx = lockedPayments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .findFirst()
                .orElse(null);
        if (paidTx == null) {
            return null;
        }

        paidTx.setStatus(PaymentStatus.REFUNDED);
        PaymentTransaction saved = paymentTransactionRepository.save(paidTx);

        PaymentStatusHistory history = new PaymentStatusHistory();
        history.setPayment(saved);
        history.setFromStatus(PaymentStatus.PAID.name());
        history.setToStatus(PaymentStatus.REFUNDED.name());
        history.setSource(source);
        history.setNote(note);
        paymentStatusHistoryRepository.save(history);
        return saved;
    }

    private void restockOrderItems(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            return;
        }
        Map<UUID, Integer> qtyByVariant = new TreeMap<>(Comparator.comparing(UUID::toString));
        for (OrderItem item : order.getItems()) {
            if (item.getVariant() != null && item.getVariant().getId() != null && item.getQuantity() != null && item.getQuantity() > 0) {
                qtyByVariant.merge(item.getVariant().getId(), item.getQuantity(), Integer::sum);
            }
        }
        for (Map.Entry<UUID, Integer> entry : qtyByVariant.entrySet()) {
            ProductVariant variant = productVariantRepository.findByIdForUpdate(entry.getKey())
                    .orElseThrow(() -> new ResourceNotFoundException("Product variant not found."));
            int currentStock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
            variant.setStockQuantity(currentStock + entry.getValue());
            productVariantRepository.save(variant);
        }
    }

    private void recordOrderHistory(Order order, OrderStatus from, OrderStatus to, User actor, String note) {
        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(order);
        history.setFromStatus(from != null ? from.name() : null);
        history.setToStatus(to.name());
        history.setChangedBy(actor);
        history.setNote(note);
        orderStatusHistoryRepository.save(history);
    }

    private UUID resolveOrderIdForRefund(UUID refundId) {
        return refundRequestRepository.findById(refundId)
                .map(r -> r.getOrder().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Refund request not found."));
    }

    private String resolveIdempotencyKey(String headerKey, String bodyKey) {
        String resolved = StringUtils.hasText(headerKey) ? headerKey.trim()
                : (StringUtils.hasText(bodyKey) ? bodyKey.trim() : null);
        if (!StringUtils.hasText(resolved)) {
            throw new BadRequestException("Idempotency key is required.");
        }
        if (resolved.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BadRequestException("Idempotency key must not exceed 100 characters.");
        }
        return resolved;
    }

    private User loadActiveCurrentUser() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        verifyActive(user);
        return user;
    }

    private void verifyActive(User user) {
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
    }

    private String normalizeNullable(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private Specification<RefundRequest> buildFilterSpecification(RefundFilterRequest filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null) {
                if (filter.getStatus() != null) {
                    predicates.add(cb.equal(root.get("status"), filter.getStatus()));
                }
                if (filter.getOrderId() != null) {
                    predicates.add(cb.equal(root.get("order").get("id"), filter.getOrderId()));
                }
                if (filter.getCustomerId() != null) {
                    predicates.add(cb.equal(root.get("customer").get("id"), filter.getCustomerId()));
                }
                if (StringUtils.hasText(filter.getOrderNumber())) {
                    predicates.add(cb.like(
                            cb.lower(root.get("order").get("orderNumber")),
                            "%" + filter.getOrderNumber().trim().toLowerCase(Locale.ROOT) + "%"
                    ));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private RefundResponse toResponse(RefundRequest r) {
        PaymentTransaction tx = r.getPaymentTransaction();
        return RefundResponse.builder()
                .refundId(r.getId())
                .orderId(r.getOrder().getId())
                .orderNumber(r.getOrder().getOrderNumber())
                .paymentTransactionId(tx != null ? tx.getId() : null)
                .customerId(r.getCustomer().getId())
                .status(r.getStatus())
                .orderStatus(r.getOrder().getStatus())
                .paymentStatus(tx != null ? tx.getStatus() : null)
                .amount(r.getAmount())
                .currency(r.getCurrency())
                .reason(r.getReason())
                .customerRefundAccount(r.getCustomerRefundAccount())
                .reviewedBy(r.getReviewedBy() != null ? r.getReviewedBy().getId() : null)
                .reviewedAt(r.getReviewedAt())
                .reviewNote(r.getReviewNote())
                .payoutReference(r.getPayoutReference())
                .restockInventory(r.isRestockInventory())
                .restockedAt(r.getRestockedAt())
                .completedAt(r.getCompletedAt())
                .createdAt(r.getCreatedAt())
                .updatedAt(r.getUpdatedAt())
                .build();
    }
}
