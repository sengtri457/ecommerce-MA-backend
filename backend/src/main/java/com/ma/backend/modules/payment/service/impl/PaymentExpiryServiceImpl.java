package com.ma.backend.modules.payment.service.impl;

import com.ma.backend.common.exception.PaymentProviderException;
import com.ma.backend.common.exception.PaymentVerificationMismatchException;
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
import com.ma.backend.modules.payment.service.PaymentExpiryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentExpiryServiceImpl implements PaymentExpiryService {

    private static final String SOURCE_EXPIRY_WORKER = "EXPIRY_WORKER";
    private static final String EXPIRY_NOTE = "Auto-cancelled: Bakong KHQR payment window expired";
    /** Stop asking after this many failures so an outage does not cost one timeout per order. */
    private static final int MAX_PROVIDER_FAILURES_PER_SWEEP = 3;

    private final OrderRepository orderRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final PaymentStatusHistoryRepository paymentStatusHistoryRepository;
    private final OrderService orderService;
    private final BakongPaymentService bakongPaymentService;
    private final InventoryReservationService inventoryReservationService;
    private final PaymentExpiryProperties properties;
    private final PlatformTransactionManager transactionManager;

    @Override
    public PaymentExpiryRunSummary processExpiredOrders(Instant now) {
        Instant effectiveNow = now != null ? now : Instant.now();
        Instant cutoff = effectiveNow.minus(properties.graceDuration());
        int batchSize = properties.getBatchSize() > 0 ? properties.getBatchSize() : 50;

        List<UUID> candidateIds = new ArrayList<>(orderRepository.findExpiredPendingOrderIds(
                OrderStatus.PAYMENT_PENDING,
                cutoff,
                PageRequest.of(0, batchSize)
        ));
        // Random order, so a few orders Bakong always rejects cannot use up every sweep's failure limit.
        Collections.shuffle(candidateIds);

        int expired = 0;
        int skipped = 0;
        int failed = 0;
        int waiting = 0;

        for (UUID orderId : candidateIds) {
            OrderOutcome outcome = expireSingleOrderWithRetry(
                    orderId, effectiveNow, cutoff, waiting < MAX_PROVIDER_FAILURES_PER_SWEEP);
            switch (outcome) {
                case EXPIRED -> expired++;
                case SKIPPED -> skipped++;
                case FAILED -> failed++;
                case WAITING -> waiting++;
            }
        }

        settleQrsOfCashOrders(cutoff, batchSize, waiting);

        int orphanExpired = sweepOrphanReservationsSafely(cutoff);

        if (!candidateIds.isEmpty() || orphanExpired > 0 || failed > 0) {
            log.info(
                    "Payment expiry sweep completed: scanned={}, expired={}, skipped={}, waitingForBakong={}, failed={}, orphanReservations={}",
                    candidateIds.size(), expired, skipped, waiting, failed, orphanExpired
            );
        }

        return new PaymentExpiryRunSummary(candidateIds.size(), expired, skipped + waiting, failed, orphanExpired);
    }

    /** A QR saved before the switch to cash can be paid until it expires, so ask about it once more after that. */
    private void settleQrsOfCashOrders(Instant cutoff, int batchSize, int providerFailures) {
        List<UUID> orderIds = new ArrayList<>(paymentTransactionRepository.findOrderIdsWithExpiredQr(
                PaymentTransaction.SWITCHED_TO_CASH, cutoff, PageRequest.of(0, batchSize)));
        Collections.shuffle(orderIds);
        for (UUID orderId : orderIds) {
            if (providerFailures >= MAX_PROVIDER_FAILURES_PER_SWEEP) {
                return;
            }
            // Whatever fails here is asked again in the next sweep.
            try {
                bakongPaymentService.settleQrAfterSwitchToCash(orderId);
            } catch (PaymentProviderException ex) {
                providerFailures++;
                log.warn("Bakong could not answer about the old QR of cash orderId={}: {}", orderId, ex.getMessage());
            } catch (RuntimeException ex) {
                log.warn("Failed to settle the old QR of cash orderId={}: {}", orderId, ex.getMessage());
            }
        }
    }

    private OrderOutcome expireSingleOrderWithRetry(UUID orderId, Instant now, Instant cutoff, boolean askBakong) {
        int maxAttempts = Math.max(properties.getMaxRetries(), 1);
        long baseBackoffMs = Math.max(properties.getRetryBackoffMs(), 0L);

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                // Isolate each order in its own short transaction so crashes or lock contention never stall the batch.
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                OrderOutcome result = txTemplate.execute(status -> expireSingleOrderInTx(orderId, now, cutoff, askBakong));
                return result != null ? result : OrderOutcome.SKIPPED;
            } catch (TransientDataAccessException ex) {
                if (attempt == maxAttempts) {
                    log.warn("Transient failure exhausting retries while expiring orderId={}: {}",
                            orderId, ex.getClass().getSimpleName());
                    return OrderOutcome.FAILED;
                }
                sleepBeforeRetry(orderId, baseBackoffMs * attempt);
            } catch (PaymentProviderException ex) {
                log.warn("Bakong could not confirm orderId={}; keeping the order waiting: {}", orderId, ex.getMessage());
                return OrderOutcome.WAITING;
            } catch (RuntimeException ex) {
                log.warn("Failed to expire overdue orderId={}: {}", orderId, ex.getMessage());
                return OrderOutcome.FAILED;
            }
        }
        return OrderOutcome.FAILED;
    }

    private OrderOutcome expireSingleOrderInTx(UUID orderId, Instant now, Instant cutoff, boolean askBakong) {
        Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);
        if (order == null
                || order.getStatus() != OrderStatus.PAYMENT_PENDING
                || order.getKhqrExpiresAt() == null
                || !order.getKhqrExpiresAt().isBefore(cutoff)) {
            return OrderOutcome.SKIPPED;
        }

        List<PaymentTransaction> lockedPayments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);
        if (lockedPayments.stream().anyMatch(p -> p.getStatus() == PaymentStatus.PAID)) {
            return OrderOutcome.SKIPPED;
        }

        if (!lockedPayments.isEmpty()) {
            if (!askBakong) {
                return OrderOutcome.WAITING;
            }
            try {
                if (bakongPaymentService.confirmPaidBeforeExpiry(orderId)) {
                    log.info("Late payment confirmed by Bakong for orderId={}", orderId);
                    return OrderOutcome.SKIPPED;
                }
            } catch (PaymentVerificationMismatchException ex) {
                // Already recorded as FAILED: this transfer does not pay for the order, so it still expires.
                log.warn("Expiring orderId={}: {}", orderId, ex.getMessage());
            }
        }

        for (PaymentTransaction payment : lockedPayments) {
            if (payment.getStatus() == PaymentStatus.PENDING) {
                payment.setStatus(PaymentStatus.EXPIRED);
                payment.setFailedAt(now);
                payment.setFailureReason(EXPIRY_NOTE);
                PaymentTransaction savedPayment = paymentTransactionRepository.save(payment);

                PaymentStatusHistory history = new PaymentStatusHistory();
                history.setPayment(savedPayment);
                history.setFromStatus(PaymentStatus.PENDING.name());
                history.setToStatus(PaymentStatus.EXPIRED.name());
                history.setSource(SOURCE_EXPIRY_WORKER);
                history.setNote(EXPIRY_NOTE);
                paymentStatusHistoryRepository.save(history);
            }
        }

        orderService.expireUnpaidOrder(orderId, EXPIRY_NOTE);
        return OrderOutcome.EXPIRED;
    }

    private int sweepOrphanReservationsSafely(Instant cutoff) {
        try {
            TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
            txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Integer count = txTemplate.execute(status -> inventoryReservationService.expireOverdueOrphanReservations(cutoff));
            return count != null ? count : 0;
        } catch (RuntimeException ex) {
            log.warn("Failed to sweep orphan overdue reservations: {}", ex.getMessage());
            return 0;
        }
    }

    private void sleepBeforeRetry(UUID orderId, long delayMs) {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.debug("Retry backoff interrupted for orderId={}", orderId);
        }
    }

    private enum OrderOutcome {
        EXPIRED,
        SKIPPED,
        FAILED,
        WAITING
    }
}
