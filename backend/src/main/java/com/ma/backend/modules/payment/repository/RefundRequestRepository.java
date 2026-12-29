package com.ma.backend.modules.payment.repository;

import com.ma.backend.modules.payment.entity.RefundRequest;
import com.ma.backend.modules.payment.enums.RefundStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RefundRequestRepository extends JpaRepository<RefundRequest, UUID>, JpaSpecificationExecutor<RefundRequest> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefundRequest r WHERE r.id = :id")
    Optional<RefundRequest> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM RefundRequest r WHERE r.order.id = :orderId ORDER BY r.createdAt DESC")
    List<RefundRequest> findByOrderIdForUpdate(@Param("orderId") UUID orderId);

    Optional<RefundRequest> findByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

    Optional<RefundRequest> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    List<RefundRequest> findByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Page<RefundRequest> findByCustomerId(UUID customerId, Pageable pageable);

    Page<RefundRequest> findByCustomerIdAndStatus(UUID customerId, RefundStatus status, Pageable pageable);

    boolean existsByOrderIdAndStatusIn(UUID orderId, Collection<RefundStatus> statuses);

    boolean existsByCustomerIdAndStatusIn(UUID customerId, Collection<RefundStatus> statuses);

    Optional<RefundRequest> findByPayoutReference(String payoutReference);

    long countByStatus(RefundStatus status);

    long countByStatusIn(Collection<RefundStatus> statuses);

    @Query("SELECT COALESCE(SUM(r.amount), 0) FROM RefundRequest r WHERE r.status = com.ma.backend.modules.payment.enums.RefundStatus.COMPLETED")
    BigDecimal sumCompletedRefundAmount();

    @Query("""
            SELECT COALESCE(SUM(r.amount), 0)
            FROM RefundRequest r
            WHERE r.status = com.ma.backend.modules.payment.enums.RefundStatus.COMPLETED
              AND r.completedAt >= :start
              AND r.completedAt < :end
            """)
    BigDecimal sumCompletedRefundAmountBetween(
            @Param("start") Instant start,
            @Param("end") Instant end
    );
}
