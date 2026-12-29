package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.common.exception.PaymentVerificationMismatchException;
import com.ma.backend.common.exception.ResourceNotFoundException;
import com.ma.backend.common.exception.UnauthorizedException;
import com.ma.backend.modules.order.dto.response.OrderDetailResponse;
import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.service.OrderService;
import com.ma.backend.modules.payment.client.BakongApiClient;
import com.ma.backend.modules.payment.client.BakongTransactionCheckResult;
import com.ma.backend.modules.payment.client.PaymentMetadataRedactor;
import com.ma.backend.modules.payment.config.BakongProperties;
import com.ma.backend.modules.payment.dto.request.AdminPaymentFilterRequest;
import com.ma.backend.modules.payment.dto.request.InitiateKhqrPaymentRequest;
import com.ma.backend.modules.payment.dto.response.AdminPaymentDetailResponse;
import com.ma.backend.modules.payment.dto.response.AdminPaymentSummaryResponse;
import com.ma.backend.modules.payment.dto.response.KhqrPaymentResponse;
import com.ma.backend.modules.payment.dto.response.PaymentStatusHistoryResponse;
import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import com.ma.backend.modules.payment.khqr.GeneratedKhqr;
import com.ma.backend.modules.payment.khqr.KhqrGenerationRequest;
import com.ma.backend.modules.payment.khqr.KhqrPayloadGenerator;
import com.ma.backend.modules.payment.repository.PaymentStatusHistoryRepository;
import com.ma.backend.modules.payment.repository.PaymentTransactionRepository;
import com.ma.backend.modules.payment.service.BakongPaymentService;
import com.ma.backend.modules.payment.service.PaymentVerificationRateLimiter;
import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.security.service.CurrentUserService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BakongPaymentServiceImpl implements BakongPaymentService {

    private static final String PROVIDER_BAKONG = "BAKONG_KHQR";

    private final OrderRepository orderRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final KhqrPayloadGenerator khqrPayloadGenerator;
    private final BakongApiClient bakongApiClient;
    private final PaymentMetadataRedactor metadataRedactor;
    private final OrderService orderService;
    private final BakongProperties bakongProperties;
    private final PaymentVerificationRateLimiter verificationRateLimiter;

    @Override
    @Transactional
    public KhqrPaymentResponse initiateKhqrPayment(InitiateKhqrPaymentRequest request) {
        if (request == null || request.getOrderId() == null) {
            throw new BadRequestException("Order ID is required.");
        }

        User customer = loadActiveCurrentUser();
        // Lock Order before PaymentTransaction across all payment flows to prevent deadlocks.
        Order order = orderRepository.findByIdForUpdate(request.getOrderId())
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new ResourceNotFoundException("Order not found.");
        }
        assertBakongPaymentOrder(order);
        if (order.getStatus() != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("KHQR payment can only be initiated for a PAYMENT_PENDING order.");
        }
        if (StringUtils.hasText(request.getCurrency())
                && !request.getCurrency().trim().equalsIgnoreCase(order.getPaymentCurrency())) {
            throw new BadRequestException("Requested currency must match order payment currency.");
        }
        if (order.getTotalAmount() == null || order.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Order total amount must be positive for KHQR payment.");
        }

        Instant now = Instant.now();
        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(order.getId());
        for (PaymentTransaction existing : lockedPayments) {
            if (existing.getStatus() == PaymentStatus.PAID) {
                throw new ConflictException("Order payment is already confirmed.");
            }
            if (existing.getStatus() == PaymentStatus.PENDING) {
                if (existing.getExpiresAt() != null && existing.getExpiresAt().isAfter(now)) {
                    return toPaymentResponse(existing, order.getStatus());
                }
                expireStalePendingTransaction(existing, now, "INITIATE_SUPERSEDED", "Previous KHQR payment expired");
            }
        }

        if (order.getKhqrExpiresAt() != null && !order.getKhqrExpiresAt().isAfter(now)) {
            throw new ConflictException("Order payment window has expired.");
        }

        // Align KHQR expiry with the order's reservation window when already set.
        Instant expiresAt = order.getKhqrExpiresAt() != null
                ? order.getKhqrExpiresAt()
                : now.plus(bakongProperties.getKhqr().expiryDuration());
        if (!expiresAt.isAfter(now)) {
            throw new ConflictException("Order payment window has expired.");
        }

        String merchantAccountId = bakongProperties.getKhqr().getMerchantAccountId().trim();
        BigDecimal payableAmount = computePayableAmount(order);
        GeneratedKhqr generated = khqrPayloadGenerator.generateDynamicKhqr(new KhqrGenerationRequest(
                merchantAccountId,
                bakongProperties.getKhqr().getAccountType(),
                bakongProperties.getKhqr().getMerchantId(),
                bakongProperties.getKhqr().getAcquiringBank(),
                bakongProperties.getKhqr().getMerchantName(),
                bakongProperties.getKhqr().getMerchantCity(),
                order.getOrderNumber(),
                payableAmount,
                order.getPaymentCurrency(),
                now,
                expiresAt,
                bakongProperties.getKhqr().getDeepLinkBaseUrl()
        ));

        String deepLink = StringUtils.hasText(generated.deepLink())
                ? generated.deepLink()
                : bakongApiClient.createDeepLink(generated.qrPayload());

        PaymentTransaction tx = new PaymentTransaction();
        tx.setOrder(order);
        tx.setProvider(PROVIDER_BAKONG);
        tx.setStatus(PaymentStatus.PENDING);
        tx.setAmount(payableAmount);
        tx.setCurrency(order.getPaymentCurrency());
        tx.setExchangeRate(order.getExchangeRate());
        tx.setMerchantAccountId(merchantAccountId);
        tx.setBillNumber(order.getOrderNumber());
        tx.setKhqrPayload(generated.qrPayload());
        tx.setKhqrMd5(generated.md5());
        tx.setKhqrDeepLink(deepLink);
        tx.setExpiresAt(expiresAt);

        PaymentTransaction saved = paymentTransactionRepository.save(tx);
        recordHistory(saved, null, PaymentStatus.PENDING.name(), "INITIATE", "Generated dynamic Bakong KHQR payload");

        order.setKhqrString(generated.qrPayload());
        order.setKhqrMd5(generated.md5());
        order.setKhqrDeepLink(deepLink);
        order.setKhqrExpiresAt(expiresAt);
        orderRepository.save(order);

        return toPaymentResponse(saved, order.getStatus());
    }

    @Override
    @Transactional
    public KhqrPaymentResponse getCustomerPaymentStatus(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        User customer = loadActiveCurrentUser();
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (!order.getCustomer().getId().equals(customer.getId())) {
            throw new ResourceNotFoundException("Order not found.");
        }
        assertBakongPaymentOrder(order);

        return toPaymentResponse(latestLockedPayment(order.getId()), order.getStatus());
    }

    @Override
    @Transactional(noRollbackFor = PaymentVerificationMismatchException.class)
    public KhqrPaymentResponse verifyCustomerPayment(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        User customer = loadActiveCurrentUser();
        verificationRateLimiter.checkAndRecord("customer:" + customer.getId() + ":" + orderId);
        VerificationOutcome outcome = verifyPaymentInternal(orderId, customer.getId(), "CUSTOMER_VERIFY", false);
        return toPaymentResponse(outcome.payment(), outcome.orderStatus());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminPaymentSummaryResponse> getAdminPayments(AdminPaymentFilterRequest filter, Pageable pageable) {
        Specification<PaymentTransaction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (filter != null) {
                if (filter.getStatus() != null) {
                    predicates.add(cb.equal(root.get("status"), filter.getStatus()));
                }
                if (filter.getOrderId() != null) {
                    predicates.add(cb.equal(root.get("order").get("id"), filter.getOrderId()));
                }
                if (StringUtils.hasText(filter.getOrderNumber())) {
                    predicates.add(cb.like(
                            cb.lower(root.get("billNumber")),
                            "%" + filter.getOrderNumber().trim().toLowerCase(Locale.ROOT) + "%"
                    ));
                }
                if (StringUtils.hasText(filter.getCurrency())) {
                    predicates.add(cb.equal(
                            cb.upper(root.get("currency")),
                            filter.getCurrency().trim().toUpperCase(Locale.ROOT)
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
        return paymentTransactionRepository.findAll(spec, pageable).map(this::toAdminSummaryResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPaymentDetailResponse getAdminPaymentDetail(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        PaymentTransaction latest = paymentTransactionRepository.findByOrderIdAndStatus(order.getId(), PaymentStatus.PAID)
                .or(() -> paymentTransactionRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found for order."));
        return toAdminDetailResponse(latest, order.getStatus());
    }

    @Override
    @Transactional(noRollbackFor = PaymentVerificationMismatchException.class)
    public AdminPaymentDetailResponse reconcileAdminPayment(UUID orderId) {
        if (orderId == null) {
            throw new BadRequestException("Order ID is required.");
        }
        VerificationOutcome outcome = verifyPaymentInternal(orderId, null, "ADMIN_RECONCILE", true);
        return toAdminDetailResponse(outcome.payment(), outcome.orderStatus());
    }

    @Override
    // The switch to cash goes on without an answer from Bakong, so that must not undo its transaction.
    @Transactional(noRollbackFor = {PaymentVerificationMismatchException.class, PaymentProviderException.class})
    public boolean confirmPaidBeforeExpiry(UUID orderId) {
        // Without a token Bakong can never answer, and waiting would hold the stock forever.
        if (!StringUtils.hasText(bakongProperties.getApi().getToken())) {
            log.warn("Bakong token is not configured; orderId={} expires without a payment check", orderId);
            return false;
        }
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        if (!PROVIDER_BAKONG.equalsIgnoreCase(order.getPaymentMethod())) {
            return false;
        }
        return verifyLockedBakongOrder(order, "EXPIRY_WORKER", true).payment().getStatus() == PaymentStatus.PAID;
    }

    @Override
    @Transactional(noRollbackFor = PaymentVerificationMismatchException.class)
    public void settleQrAfterSwitchToCash(UUID orderId) {
        String source = "SWITCHED_TO_COD_CHECK";
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));
        for (PaymentTransaction payment : paymentTransactionRepository.findByOrderIdForUpdate(orderId)) {
            if (!PaymentTransaction.SWITCHED_TO_CASH.equals(payment.getFailureReason())) {
                continue;
            }
            // Without a token Bakong can never answer, so asking again every minute would be pointless.
            if (StringUtils.hasText(bakongProperties.getApi().getToken())) {
                checkWithBakong(order, payment, source);
            }
            if (PaymentTransaction.SWITCHED_TO_CASH.equals(payment.getFailureReason())) {
                expireStalePendingTransaction(payment, Instant.now(), source, "KHQR expired unpaid after the switch to cash");
            }
        }
    }

    private VerificationOutcome verifyPaymentInternal(
            UUID orderId,
            UUID expectedCustomerId,
            String source,
            boolean recheckClosedPayment
    ) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        if (expectedCustomerId != null && !order.getCustomer().getId().equals(expectedCustomerId)) {
            throw new ResourceNotFoundException("Order not found.");
        }
        assertBakongPaymentOrder(order);

        return verifyLockedBakongOrder(order, source, recheckClosedPayment);
    }

    private VerificationOutcome verifyLockedBakongOrder(
            Order order,
            String source,
            boolean recheckClosedPayment
    ) {
        PaymentTransaction payment = latestLockedPayment(order.getId());
        if (payment.getStatus() == PaymentStatus.PAID) {
            return new VerificationOutcome(payment, order.getStatus());
        }
        if (payment.getStatus() != PaymentStatus.PENDING && !recheckClosedPayment) {
            return new VerificationOutcome(payment, order.getStatus());
        }

        if (order.getStatus() != OrderStatus.PAYMENT_PENDING && order.getStatus() != OrderStatus.CANCELLED) {
            throw new ConflictException("Order is not awaiting payment.");
        }
        if (!recheckClosedPayment) {
            return checkWithBakong(order, payment, source);
        }

        // The customer may have paid an older QR of this order, so ask about every one of them.
        PaymentVerificationMismatchException mismatch = null;
        for (PaymentTransaction candidate : paymentTransactionRepository.findByOrderIdForUpdate(order.getId())) {
            try {
                VerificationOutcome outcome = checkWithBakong(order, candidate, source);
                if (outcome.payment().getStatus() == PaymentStatus.PAID) {
                    return outcome;
                }
            } catch (PaymentVerificationMismatchException ex) {
                mismatch = ex;
            }
        }
        if (mismatch != null) {
            throw mismatch;
        }
        return new VerificationOutcome(payment, order.getStatus());
    }

    private VerificationOutcome checkWithBakong(Order order, PaymentTransaction payment, String source) {
        if (!StringUtils.hasText(payment.getKhqrMd5())) {
            return new VerificationOutcome(payment, order.getStatus());
        }
        Instant now = Instant.now();
        boolean orderCancelled = order.getStatus() == OrderStatus.CANCELLED;
        BakongTransactionCheckResult result = bakongApiClient.checkTransactionByMd5(payment.getKhqrMd5());
        if (result.outcome() == BakongTransactionCheckResult.Outcome.NOT_FOUND) {
            if (payment.getStatus() == PaymentStatus.PENDING) {
                if (payment.getExpiresAt() != null && !payment.getExpiresAt().isAfter(now)) {
                    expireStalePendingTransaction(payment, now, source, "KHQR payment expired");
                } else if (orderCancelled) {
                    markFailed(payment, PaymentStatus.PENDING, now, source, "Order was already cancelled", null);
                }
            }
            return new VerificationOutcome(payment, order.getStatus());
        }

        String redactedJson = metadataRedactor.toRedactedJson(result);
        PaymentStatus previousStatus = payment.getStatus();
        if (result.outcome() == BakongTransactionCheckResult.Outcome.FAILED) {
            String reason = StringUtils.hasText(result.responseMessage())
                    ? truncate(result.responseMessage().trim(), 255)
                    : "Bakong transaction failed";
            markFailed(payment, previousStatus, now, source, reason, redactedJson);
            return new VerificationOutcome(payment, order.getStatus());
        }

        String mismatch = validateAuthoritativePaidResult(payment, result);
        if (mismatch != null) {
            log.warn("Bakong verification mismatch for orderId={} paymentId={}: {}", order.getId(), payment.getId(), mismatch);
            markFailed(payment, previousStatus, now, source, truncate(mismatch, 255), redactedJson);
            throw new PaymentVerificationMismatchException("Bakong transaction verification failed: " + mismatch);
        }

        String txHash = result.transactionHash().trim();
        boolean switchedToCash = PaymentMethod.CASH_ON_DELIVERY.name().equalsIgnoreCase(order.getPaymentMethod());
        if (switchedToCash && (order.getStatus() == OrderStatus.DELIVERED || order.getStatus() == OrderStatus.REFUNDED)) {
            // An order has one PAID payment, and here that is the cash.
            String reason = "This order was paid by KHQR and in cash. The KHQR payment must be refunded.";
            payment.setProviderTransactionId(txHash);
            markFailed(payment, previousStatus, now, source, reason, redactedJson);
            orderService.addOrderNote(order.getId(), reason + " KHQR transaction: " + txHash);
            log.warn("orderId={} was paid by KHQR and in cash; manual refund needed", order.getId());
            return new VerificationOutcome(payment, order.getStatus());
        }

        payment.setStatus(PaymentStatus.PAID);
        payment.setProviderTransactionId(txHash);
        payment.setVerifiedAt(now);
        payment.setFailedAt(null);
        payment.setFailureReason(null);
        payment.setRedactedProviderMetadata(redactedJson);
        PaymentTransaction saved = paymentTransactionRepository.save(payment);
        recordHistory(saved, previousStatus.name(), PaymentStatus.PAID.name(), source,
                orderCancelled
                        ? "Paid, but the order was already cancelled: refund the customer manually"
                        : "Verified via Bakong check_transaction_by_md5");

        // The stock is already back on sale, so a cancelled order must not be revived.
        if (orderCancelled) {
            log.warn("Payment confirmed for cancelled orderId={}; manual refund needed", order.getId());
            if (switchedToCash) {
                orderService.addOrderNote(order.getId(),
                        "This cancelled order was paid by KHQR. The payment must be refunded. KHQR transaction: " + txHash);
            }
            return new VerificationOutcome(saved, order.getStatus());
        }
        if (switchedToCash) {
            orderService.markCashOrderPaidByKhqr(order.getId(), txHash);
            return new VerificationOutcome(saved, order.getStatus());
        }

        OrderDetailResponse updatedOrder = orderService.markOrderPaid(
                order.getId(),
                txHash,
                "Bakong KHQR verified (" + source + ")"
        );
        OrderStatus resultingOrderStatus = updatedOrder != null && updatedOrder.getStatus() != null
                ? updatedOrder.getStatus()
                : OrderStatus.PAID;
        return new VerificationOutcome(saved, resultingOrderStatus);
    }

    private String validateAuthoritativePaidResult(
            PaymentTransaction payment,
            BakongTransactionCheckResult result
    ) {
        if (!StringUtils.hasText(result.transactionHash())) {
            return "Missing provider transaction hash.";
        }
        String txHash = result.transactionHash().trim();
        Optional<PaymentTransaction> replay = paymentTransactionRepository.findByProviderTransactionId(txHash);
        if (replay.isPresent() && !replay.get().getId().equals(payment.getId())) {
            return "Provider transaction ID is already bound to another payment.";
        }
        if (!StringUtils.hasText(result.toAccountId())
                || !payment.getMerchantAccountId().equalsIgnoreCase(result.toAccountId().trim())) {
            return "Merchant account mismatch.";
        }
        if (!StringUtils.hasText(result.currency())
                || !payment.getCurrency().equalsIgnoreCase(result.currency().trim())) {
            return "Payment currency mismatch.";
        }
        if (result.amount() == null || result.amount().compareTo(payment.getAmount()) != 0) {
            return "Payment amount mismatch.";
        }
        // externalRef is the paying bank's own reference, not our order number; the MD5 already ties the QR to the order.
        return null;
    }

    private void expireStalePendingTransaction(
            PaymentTransaction payment,
            Instant now,
            String source,
            String reason
    ) {
        PaymentStatus previous = payment.getStatus();
        payment.setStatus(PaymentStatus.EXPIRED);
        payment.setFailedAt(now);
        payment.setFailureReason(truncate(reason, 255));
        PaymentTransaction saved = paymentTransactionRepository.save(payment);
        recordHistory(saved, previous.name(), PaymentStatus.EXPIRED.name(), source, reason);
    }

    private void markFailed(
            PaymentTransaction payment,
            PaymentStatus previousStatus,
            Instant now,
            String source,
            String reason,
            String redactedMetadata
    ) {
        payment.setStatus(PaymentStatus.FAILED);
        payment.setFailedAt(now);
        payment.setFailureReason(truncate(reason, 255));
        if (redactedMetadata != null) {
            payment.setRedactedProviderMetadata(redactedMetadata);
        }
        PaymentTransaction saved = paymentTransactionRepository.save(payment);
        recordHistory(saved, previousStatus.name(), PaymentStatus.FAILED.name(), source, reason);
    }

    private void assertBakongPaymentOrder(Order order) {
        if (!PROVIDER_BAKONG.equalsIgnoreCase(order.getPaymentMethod())) {
            throw new BadRequestException("Order payment method is not BAKONG_KHQR.");
        }
    }

    private PaymentTransaction latestLockedPayment(UUID orderId) {
        List<PaymentTransaction> locked = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        if (locked.isEmpty()) {
            throw new ResourceNotFoundException("Payment not found for order.");
        }
        return locked.stream()
                .filter(p -> p.getStatus() == PaymentStatus.PAID)
                .findFirst()
                .orElseGet(locked::getFirst);
    }

    private BigDecimal computePayableAmount(Order order) {
        if ("KHR".equalsIgnoreCase(order.getPaymentCurrency())) {
            return order.getTotalAmount().setScale(0, RoundingMode.HALF_UP).setScale(2, RoundingMode.UNNECESSARY);
        }
        return order.getTotalAmount().setScale(2, RoundingMode.HALF_UP);
    }

    private void recordHistory(
            PaymentTransaction payment,
            String fromStatus,
            String toStatus,
            String source,
            String note
    ) {
        PaymentStatusHistory entry = new PaymentStatusHistory();
        entry.setPayment(payment);
        entry.setFromStatus(fromStatus);
        entry.setToStatus(toStatus);
        entry.setSource(source);
        entry.setNote(note);
        paymentStatusHistoryRepository.save(entry);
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

    private String truncate(String value, int maxLen) {
        return value != null && value.length() > maxLen ? value.substring(0, maxLen) : value;
    }

    private KhqrPaymentResponse toPaymentResponse(PaymentTransaction tx, OrderStatus orderStatus) {
        return KhqrPaymentResponse.builder()
                .paymentId(tx.getId())
                .orderId(tx.getOrder().getId())
                .orderNumber(tx.getOrder().getOrderNumber())
                .orderStatus(orderStatus)
                .paymentStatus(tx.getStatus())
                .provider(tx.getProvider())
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .exchangeRate(tx.getExchangeRate())
                .qrPayload(tx.getKhqrPayload())
                .md5(tx.getKhqrMd5())
                .deepLink(tx.getKhqrDeepLink())
                .providerTransactionId(tx.getProviderTransactionId())
                .expiresAt(tx.getExpiresAt())
                .verifiedAt(tx.getVerifiedAt())
                .failureReason(tx.getFailureReason())
                .createdAt(tx.getCreatedAt())
                .build();
    }

    private AdminPaymentDetailResponse toAdminDetailResponse(PaymentTransaction tx, OrderStatus orderStatus) {
        List<PaymentStatusHistoryResponse> history = paymentStatusHistoryRepository
                .findByPaymentIdOrderByChangedAtDesc(tx.getId())
                .stream()
                .map(entry -> PaymentStatusHistoryResponse.builder()
                        .id(entry.getId())
                        .fromStatus(entry.getFromStatus())
                        .toStatus(entry.getToStatus())
                        .source(entry.getSource())
                        .note(entry.getNote())
                        .changedAt(entry.getChangedAt())
                        .build())
                .toList();

        return AdminPaymentDetailResponse.builder()
                .paymentId(tx.getId())
                .orderId(tx.getOrder().getId())
                .orderNumber(tx.getOrder().getOrderNumber())
                .orderStatus(orderStatus)
                .paymentStatus(tx.getStatus())
                .provider(tx.getProvider())
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .exchangeRate(tx.getExchangeRate())
                .merchantAccountId(tx.getMerchantAccountId())
                .billNumber(tx.getBillNumber())
                .md5(tx.getKhqrMd5())
                .providerTransactionId(tx.getProviderTransactionId())
                .expiresAt(tx.getExpiresAt())
                .verifiedAt(tx.getVerifiedAt())
                .failedAt(tx.getFailedAt())
                .failureReason(tx.getFailureReason())
                .redactedProviderMetadata(tx.getRedactedProviderMetadata())
                .createdAt(tx.getCreatedAt())
                .updatedAt(tx.getUpdatedAt())
                .statusHistory(history)
                .build();
    }

    private AdminPaymentSummaryResponse toAdminSummaryResponse(PaymentTransaction tx) {
        return AdminPaymentSummaryResponse.builder()
                .paymentId(tx.getId())
                .orderId(tx.getOrder().getId())
                .orderNumber(tx.getOrder().getOrderNumber())
                .orderStatus(tx.getOrder().getStatus())
                .paymentStatus(tx.getStatus())
                .provider(tx.getProvider())
                .amount(tx.getAmount())
                .currency(tx.getCurrency())
                .md5(tx.getKhqrMd5())
                .providerTransactionId(tx.getProviderTransactionId())
                .expiresAt(tx.getExpiresAt())
                .verifiedAt(tx.getVerifiedAt())
                .failedAt(tx.getFailedAt())
                .createdAt(tx.getCreatedAt())
                .build();
    }

    private record VerificationOutcome(PaymentTransaction payment, OrderStatus orderStatus) {}
}
