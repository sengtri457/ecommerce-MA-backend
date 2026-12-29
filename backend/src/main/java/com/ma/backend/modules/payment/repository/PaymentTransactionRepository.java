package com.ma.backend.modules.payment.repository;

import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository
        extends JpaRepository<PaymentTransaction, UUID>, JpaSpecificationExecutor<PaymentTransaction> {

    Optional<PaymentTransaction> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Optional<PaymentTransaction> findByOrderIdAndStatus(UUID orderId, PaymentStatus status);

    Optional<PaymentTransaction> findByProviderTransactionId(String providerTransactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.order.id = :orderId ORDER BY p.createdAt DESC")
    List<PaymentTransaction> findByOrderIdForUpdate(@Param("orderId") UUID orderId);

    // shortcut: reads the whole table once a minute, add an index when it holds hundreds of thousands of rows
    @Query("""
            SELECT p.order.id FROM PaymentTransaction p
            WHERE p.status = com.ma.backend.modules.payment.enums.PaymentStatus.FAILED
              AND p.failureReason = :reason
              AND p.expiresAt < :cutoff
            ORDER BY p.expiresAt ASC, p.id ASC
            """)
    List<UUID> findOrderIdsWithExpiredQr(
            @Param("reason") String reason,
            @Param("cutoff") Instant cutoff,
            Pageable pageable
    );
}
