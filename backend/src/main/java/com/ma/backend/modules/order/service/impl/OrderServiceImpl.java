package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.config.ShippingPolicyProperties;
import com.ma.backend.modules.catalog.entity.ProductVariant;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.enums.ReservationStatus;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.order.dto.request.OrderActionNoteRequest;
import com.ma.backend.modules.order.dto.request.OrderFilterRequest;
import com.ma.backend.modules.order.dto.response.CheckoutItemSnapshotResponse;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.dto.response.OrderStatusHistoryResponse;
import com.ma.backend.modules.order.dto.response.OrderSummaryResponse;
import com.ma.backend.modules.order.dto.response.ShippingAddressSnapshotResponse;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.entity.OrderStatusHistory;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.repository.OrderStatusHistoryRepository;
import com.ma.backend.modules.order.service.OrderService;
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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private static final Set<OrderStatus> REFUND_ELIGIBLE_STATUSES = EnumSet.of(
            OrderStatus.PAID,
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.DELIVERED
    );
    private static final Set<OrderStatus> UNSHIPPED_COD_CANCEL_RESTOCK_STATUSES = EnumSet.of(
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP
    );

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    private final UserRepository userRepository;
    private final InventoryReservationService inventoryReservationService;
    private final OrderStatusTransitionPolicy transitionPolicy;
    private final CurrentUserService currentUserService;
    private final RefundService refundService;
    private final PromotionService promotionService;
    private final ShippingPolicyProperties shippingPolicyProperties;
    private final RefundProperties refundProperties;
    private final ProductVariantRepository productVariantRepository;

    @Override
    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> getCustomerOrders(OrderFilterRequest filter, Pageable pageable) {
        User customer = loadActiveCurrentUser();
        Specification<Order> spec = buildSpecification(filter, customer.getId());
        return orderRepository.findAll(spec, pageable).map(this::toSummaryResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDetailResponse getCustomerOrderDetail(UUID orderId) {
        User customer = loadActiveCurrentUser();
        Order order = orderRepository.findByIdAndCustomerId(orderId, customer.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        return toDetailResponse(order);
    }

    @Override
    @Transactional
    public OrderDetailResponse cancelCustomerOrder(UUID orderId, OrderActionNoteRequest request) {
        User customer = loadActiveCurrentUser();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new ResourceNotFoundException("Order not found.");
        }
        boolean isCod = isCashOnDelivery(order);
        if (isCod) {
            if (order.getStatus() != OrderStatus.PROCESSING) {
                throw new ConflictException(
                        "Cash on Delivery orders can only be cancelled by the customer while processing (before ready for pickup)."
                );
            }
        } else if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("Orders can only be cancelled by the customer while payment is pending.");
        }

        OrderStatus previous = order.getStatus();
        transitionPolicy.assertCanTransition(previous, OrderStatus.CANCELLED);

        String reason = extractNote(request, "Cancelled by customer");
        if (isCod && UNSHIPPED_COD_CANCEL_RESTOCK_STATUSES.contains(previous)) {
            restockOrderItems(order);
        } else {
            releaseActiveReservationsIfPresent(order.getId(), reason);
        }
        if (order.getPromotionId() != null) {
            promotionService.releaseUsageForOrder(order.getId());
        }
        cancelPendingPaymentsIfPresent(order.getId(), "CUSTOMER_CANCEL", reason);

        order.setStatus(OrderStatus.CANCELLED);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.CANCELLED, customer, reason);
        return toDetailResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> getAdminOrders(OrderFilterRequest filter, Pageable pageable) {
        Specification<Order> spec = buildSpecification(filter, filter != null ? filter.getCustomerId() : null);
        return orderRepository.findAll(spec, pageable).map(this::toSummaryResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDetailResponse getAdminOrderDetail(UUID orderId) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        return toDetailResponse(order);
    }

    @Override
    @Transactional
    public OrderDetailResponse markProcessing(UUID orderId, OrderActionNoteRequest request) {
        return transitionAsAdmin(orderId, OrderStatus.PROCESSING, extractNote(request, "Order moved to processing"));
    }

    @Override
    @Transactional
    public OrderDetailResponse markReadyForPickup(UUID orderId, OrderActionNoteRequest request) {
        return transitionAsAdmin(orderId, OrderStatus.READY_FOR_PICKUP, extractNote(request, "Order ready for pickup"));
    }

    @Override
    @Transactional
    public OrderDetailResponse markDispatched(UUID orderId, OrderActionNoteRequest request) {
        return transitionAsAdmin(orderId, OrderStatus.DISPATCHED, extractNote(request, "Order dispatched"));
    }

    @Override
    @Transactional
    public OrderDetailResponse markOutForDelivery(UUID orderId, OrderActionNoteRequest request) {
        return transitionAsAdmin(orderId, OrderStatus.OUT_FOR_DELIVERY, extractNote(request, "Order out for delivery"));
    }

    @Override
    @Transactional
    public OrderDetailResponse markDelivered(UUID orderId, OrderActionNoteRequest request) {
        return transitionAsAdmin(orderId, OrderStatus.DELIVERED, extractNote(request, "Order delivered"));
    }

    @Override
    @Transactional
    public OrderDetailResponse cancelAdminOrder(UUID orderId, OrderActionNoteRequest request) {
        User admin = loadActiveCurrentUser();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        transitionPolicy.assertCanTransition(previous, OrderStatus.CANCELLED);

        String reason = extractNote(request, "Cancelled by administrator");
        if (isCashOnDelivery(order) && UNSHIPPED_COD_CANCEL_RESTOCK_STATUSES.contains(previous)) {
            restockOrderItems(order);
        } else {
            releaseActiveReservationsIfPresent(order.getId(), reason);
        }
        if (order.getPromotionId() != null) {
            promotionService.releaseUsageForOrder(order.getId());
        }
        cancelPendingPaymentsIfPresent(order.getId(), "ADMIN_CANCEL", reason);

        order.setStatus(OrderStatus.CANCELLED);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.CANCELLED, admin, reason);
        return toDetailResponse(saved);
    }

    @Override
    @Transactional
    public OrderDetailResponse refundOrder(UUID orderId, OrderActionNoteRequest request) {
        User admin = loadActiveCurrentUser();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        transitionPolicy.assertCanTransition(previous, OrderStatus.REFUNDED);
        if (isCashOnDelivery(order) && previous != OrderStatus.DELIVERED) {
            throw new ConflictException(
                    "Cash on Delivery orders cannot be refunded before delivery; cancel the order instead."
            );
        }

        String note = extractNote(request, "Order refunded");
        refundService.completeDirectAdminRefund(order, admin, note);

        order.setStatus(OrderStatus.REFUNDED);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.REFUNDED, admin, note);
        return toDetailResponse(saved);
    }

    @Override
    @Transactional
    public OrderDetailResponse markOrderPaid(UUID orderId, String paymentTransactionId, String note) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        transitionPolicy.assertCanTransition(previous, OrderStatus.PAID);

        if (StringUtils.hasText(paymentTransactionId)) {
            order.setPaymentTransactionId(paymentTransactionId.trim());
        }
        inventoryReservationService.consumeByOrderId(order.getId());

        order.setStatus(OrderStatus.PAID);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.PAID, null,
                StringUtils.hasText(note) ? note.trim() : "Payment confirmed");
        return toDetailResponse(saved);
    }

    @Override
    @Transactional
    public void markCashOrderPaidByKhqr(UUID orderId, String paymentTransactionId) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        String note = "KHQR payment confirmed after the switch to cash: do not collect cash";
        cancelPendingPaymentsIfPresent(orderId, "PAID_BY_KHQR", note);
        order.setPaymentMethod(PaymentMethod.BAKONG_KHQR.name());
        order.setPaymentTransactionId(paymentTransactionId);
        Order saved = orderRepository.save(order);
        // The order keeps its status. The PAID entry gives the refund window and the receipt their payment date.
        recordHistory(saved, order.getStatus(), OrderStatus.PAID, null, note);
    }

    @Override
    @Transactional
    public void addOrderNote(UUID orderId, String note) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        recordHistory(order, order.getStatus(), order.getStatus(), null, note);
    }

    @Override
    @Transactional
    public OrderDetailResponse expireUnpaidOrder(UUID orderId, String note) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        if (previous != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("Only PAYMENT_PENDING orders can expire.");
        }
        transitionPolicy.assertCanTransition(previous, OrderStatus.CANCELLED);

        String reason = StringUtils.hasText(note) ? note.trim() : "Payment expired; order cancelled";
        expireActiveReservationsIfPresent(order.getId(), reason);
        if (order.getPromotionId() != null) {
            promotionService.releaseUsageForOrder(order.getId());
        }

        order.setStatus(OrderStatus.CANCELLED);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.CANCELLED, null, reason);
        return toDetailResponse(saved);
    }

    private OrderDetailResponse transitionAsAdmin(UUID orderId, OrderStatus targetStatus, String note) {
        User admin = loadActiveCurrentUser();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        transitionPolicy.assertCanTransition(previous, targetStatus);

        Instant now = Instant.now();
        if (targetStatus == OrderStatus.DISPATCHED && order.getDispatchedAt() == null) {
            order.setDispatchedAt(now);
        }
        if (targetStatus == OrderStatus.DELIVERED && order.getDeliveredAt() == null) {
            order.setDeliveredAt(now);
        }
        if (targetStatus == OrderStatus.DELIVERED && isCashOnDelivery(order)) {
            settleCodPaymentOnDelivery(order, now, note);
        }

        order.setStatus(targetStatus);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, targetStatus, admin, note);
        return toDetailResponse(saved);
    }

    private void releaseActiveReservationsIfPresent(UUID orderId, String reason) {
        if (hasActiveReservations(orderId)) {
            inventoryReservationService.releaseByOrderId(orderId, reason);
        }
    }

    private void expireActiveReservationsIfPresent(UUID orderId, String reason) {
        // Only expire active holds; consumed reservations on paid orders remain committed.
        if (hasActiveReservations(orderId)) {
            inventoryReservationService.expireByOrderId(orderId, reason);
        }
    }

    private void cancelPendingPaymentsIfPresent(UUID orderId, String source, String reason) {
        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        if (lockedPayments == null || lockedPayments.isEmpty()) {
            return;
        }

        Instant now = Instant.now();
        String truncatedReason = reason != null && reason.length() > 255 ? reason.substring(0, 255) : reason;
        for (PaymentTransaction payment : lockedPayments) {
            if (payment.getStatus() != PaymentStatus.PENDING) {
                continue;
            }
            PaymentStatus targetStatus = (payment.getExpiresAt() != null && !payment.getExpiresAt().isAfter(now))
                    ? PaymentStatus.EXPIRED
                    : PaymentStatus.FAILED;
            payment.setStatus(targetStatus);
            payment.setFailedAt(now);
            payment.setFailureReason(truncatedReason);
            PaymentTransaction saved = paymentTransactionRepository.save(payment);

            PaymentStatusHistory entry = new PaymentStatusHistory();
            entry.setPayment(saved != null ? saved : payment);
            entry.setFromStatus(PaymentStatus.PENDING.name());
            entry.setToStatus(targetStatus.name());
            entry.setSource(source);
            entry.setNote(reason);
            paymentStatusHistoryRepository.save(entry);
        }
    }

    private boolean hasActiveReservations(UUID orderId) {
        List<InventoryReservationSummary> reservations = inventoryReservationService.getReservationsByOrderId(orderId);
        return reservations != null
                && reservations.stream().anyMatch(r -> r.status() == ReservationStatus.ACTIVE);
    }

    private void recordHistory(
            Order order,
            OrderStatus from,
            OrderStatus to,
            User actor,
            String note
    ) {
        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(order);
        history.setFromStatus(from != null ? from.name() : null);
        history.setToStatus(to.name());
        history.setChangedBy(actor);
        history.setNote(note);
        orderStatusHistoryRepository.save(history);
    }

    private User loadActiveCurrentUser() {
        UUID userId = currentUserService.getUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found."));
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is inactive.");
        }
        return user;
    }

    private Specification<Order> buildSpecification(OrderFilterRequest filter, UUID effectiveCustomerId) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (effectiveCustomerId != null) {
                predicates.add(cb.equal(root.get("customer").get("id"), effectiveCustomerId));
            }
            if (filter != null) {
                if (filter.getStatus() != null) {
                    predicates.add(cb.equal(root.get("status"), filter.getStatus()));
                }
                if (StringUtils.hasText(filter.getOrderNumber())) {
                    predicates.add(cb.like(
                            cb.lower(root.get("orderNumber")),
                            "%" + filter.getOrderNumber().trim().toLowerCase(Locale.ROOT) + "%"
                    ));
                }
                if (filter.getCreatedFrom() != null) {
                    predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.getCreatedFrom()));
                }
                if (filter.getCreatedTo() != null) {
                    predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.getCreatedTo()));
                }
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private String extractNote(OrderActionNoteRequest request, String defaultNote) {
        return (request != null && StringUtils.hasText(request.getNote()))
                ? request.getNote().trim()
                : defaultNote;
    }

    private OrderSummaryResponse toSummaryResponse(Order order) {
        int itemCount = order.getItems().stream()
                .mapToInt(item -> item.getQuantity() != null ? item.getQuantity() : 0)
                .sum();
        LocalDate estimatedShipDate = isShipDateApplicable(order.getStatus())
                ? shippingPolicyProperties.calculateEstimatedShipDate(order.getCreatedAt())
                : null;
        return OrderSummaryResponse.builder()
                .orderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerId(order.getCustomer().getId())
                .status(order.getStatus())
                .itemCount(itemCount)
                .totalAmount(order.getTotalAmount())
                .currency(order.getPaymentCurrency())
                .paymentMethod(order.getPaymentMethod())
                .estimatedShipDate(estimatedShipDate)
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }

    private OrderDetailResponse toDetailResponse(Order order) {
        List<CheckoutItemSnapshotResponse> items = order.getItems().stream()
                .map(item -> CheckoutItemSnapshotResponse.builder()
                        .variantId(item.getVariant().getId())
                        .productId(item.getProduct().getId())
                        .sku(item.getVariant().getSku())
                        .title(item.getSnapshotTitle())
                        .brand(item.getSnapshotBrand())
                        .colorName(item.getSnapshotColor())
                        .size(item.getSnapshotSize())
                        .imageUrl(item.getSnapshotImageUrl())
                        .unitPrice(item.getSnapshotUnitPrice())
                        .quantity(item.getQuantity())
                        .lineTotal(item.getSnapshotUnitPrice()
                                .multiply(BigDecimal.valueOf(item.getQuantity()))
                                .setScale(2, RoundingMode.HALF_UP))
                        .build())
                .toList();

        List<OrderStatusHistoryResponse> history = orderStatusHistoryRepository
                .findByOrderIdOrderByChangedAtDesc(order.getId())
                .stream()
                .map(entry -> OrderStatusHistoryResponse.builder()
                        .id(entry.getId())
                        .fromStatus(entry.getFromStatus())
                        .toStatus(entry.getToStatus())
                        .changedBy(entry.getChangedBy() != null ? entry.getChangedBy().getId() : null)
                        .note(entry.getNote())
                        .changedAt(entry.getChangedAt())
                        .build())
                .toList();

        ShippingAddressSnapshotResponse address = ShippingAddressSnapshotResponse.builder()
                .shippingAddressId(order.getShippingAddressId())
                .recipientName(order.getRecipientName())
                .recipientPhone(order.getRecipientPhone())
                .street(order.getShippingStreet())
                .city(order.getShippingCity())
                .country(order.getShippingCountry())
                .build();

        Instant paidAt = history.stream()
                .filter(entry -> OrderStatus.PAID.name().equals(entry.getToStatus()))
                .map(OrderStatusHistoryResponse::getChangedAt)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(order.getCreatedAt());
        LocalDate estimatedShipDate = isShipDateApplicable(order.getStatus())
                ? shippingPolicyProperties.calculateEstimatedShipDate(paidAt)
                : null;
        Instant refundEligibleUntil;
        if (isCashOnDelivery(order)) {
            Instant codAnchor = order.getDeliveredAt();
            refundEligibleUntil = (order.getStatus() == OrderStatus.DELIVERED && codAnchor != null)
                    ? codAnchor.plus(refundProperties.windowDuration())
                    : null;
        } else {
            refundEligibleUntil = (REFUND_ELIGIBLE_STATUSES.contains(order.getStatus()) && paidAt != null)
                    ? paidAt.plus(refundProperties.windowDuration())
                    : null;
        }

        return OrderDetailResponse.builder()
                .orderId(order.getId())
                .orderNumber(order.getOrderNumber())
                .customerId(order.getCustomer().getId())
                .courierId(order.getCourier() != null ? order.getCourier().getId() : null)
                .status(order.getStatus())
                .paymentMethod(order.getPaymentMethod())
                .currency(order.getPaymentCurrency())
                .exchangeRate(order.getExchangeRate())
                .paymentExpiresAt(order.getKhqrExpiresAt())
                .paymentTransactionId(order.getPaymentTransactionId())
                .subtotal(order.getSubtotal())
                .shippingFee(order.getShippingFee())
                .discountAmount(order.getDiscountAmount())
                .totalAmount(order.getTotalAmount())
                .shippingAddress(address)
                .items(items)
                .statusHistory(history)
                .notes(order.getNotes())
                .estimatedShipDate(estimatedShipDate)
                .refundWindowDays(refundProperties.resolvedWindowDays())
                .refundEligibleUntil(refundEligibleUntil)
                .dispatchedAt(order.getDispatchedAt())
                .deliveredAt(order.getDeliveredAt())
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }

    private boolean isShipDateApplicable(OrderStatus status) {
        return status != null && status != OrderStatus.CANCELLED && status != OrderStatus.REFUNDED;
    }

    private boolean isCashOnDelivery(Order order) {
        return order != null
                && PaymentMethod.CASH_ON_DELIVERY.name().equalsIgnoreCase(order.getPaymentMethod());
    }

    private void settleCodPaymentOnDelivery(Order order, Instant now, String note) {
        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(order.getId());
        PaymentTransaction alreadyPaid = lockedPayments == null ? null : lockedPayments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .findFirst()
                .orElse(null);
        if (alreadyPaid != null) {
            if (!StringUtils.hasText(order.getPaymentTransactionId())
                    && StringUtils.hasText(alreadyPaid.getProviderTransactionId())) {
                order.setPaymentTransactionId(alreadyPaid.getProviderTransactionId());
            }
            return;
        }

        String codTxRef = "COD-" + order.getOrderNumber();
        PaymentTransaction codTx = lockedPayments == null ? null : lockedPayments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PENDING)
                .findFirst()
                .orElse(null);
        String previousStatus;
        if (codTx == null) {
            codTx = new PaymentTransaction();
            codTx.setOrder(order);
            codTx.setProvider(PaymentMethod.CASH_ON_DELIVERY.name());
            codTx.setAmount(order.getTotalAmount());
            codTx.setCurrency(order.getPaymentCurrency());
            codTx.setExchangeRate(order.getExchangeRate());
            codTx.setBillNumber(order.getOrderNumber());
            previousStatus = null;
        } else {
            previousStatus = codTx.getStatus().name();
        }

        codTx.setStatus(PaymentStatus.PAID);
        codTx.setProviderTransactionId(codTxRef);
        codTx.setVerifiedAt(now);
        codTx.setFailedAt(null);
        codTx.setFailureReason(null);
        PaymentTransaction savedTx = paymentTransactionRepository.save(codTx);

        PaymentStatusHistory paymentHistory = new PaymentStatusHistory();
        paymentHistory.setPayment(savedTx != null ? savedTx : codTx);
        paymentHistory.setFromStatus(previousStatus);
        paymentHistory.setToStatus(PaymentStatus.PAID.name());
        paymentHistory.setSource("COD_DELIVERED");
        paymentHistory.setNote(StringUtils.hasText(note)
                ? "Cash on Delivery collected upon delivery: " + note
                : "Cash on Delivery collected upon delivery");
        paymentStatusHistoryRepository.save(paymentHistory);

        order.setPaymentTransactionId(codTxRef);
    }

    private void restockOrderItems(Order order) {
        if (order.getItems() == null || order.getItems().isEmpty()) {
            return;
        }
        Map<UUID, Integer> qtyByVariant = new TreeMap<>(Comparator.comparing(UUID::toString));
        for (OrderItem item : order.getItems()) {
            if (item.getVariant() != null
                    && item.getVariant().getId() != null
                    && item.getQuantity() != null
                    && item.getQuantity() > 0) {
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
}
