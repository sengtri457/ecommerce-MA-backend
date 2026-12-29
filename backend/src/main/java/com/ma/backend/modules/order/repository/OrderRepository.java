package com.ma.backend.modules.order.repository;

import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.order.enums.OrderStatus;
import jakarta.persistence.LockModeType;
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

public interface OrderRepository extends JpaRepository<Order, UUID>, JpaSpecificationExecutor<Order> {

    Optional<Order> findByCustomerIdAndIdempotencyKey(UUID customerId, String idempotencyKey);

    Optional<Order> findByIdAndCustomerId(UUID id, UUID customerId);

    Optional<Order> findByOrderNumber(String orderNumber);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM Order o WHERE o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            SELECT o.id FROM Order o
            WHERE o.status = :status
              AND o.khqrExpiresAt IS NOT NULL
              AND o.khqrExpiresAt < :cutoff
            ORDER BY o.khqrExpiresAt ASC, o.id ASC
            """)
    List<UUID> findExpiredPendingOrderIds(
            @Param("status") OrderStatus status,
            @Param("cutoff") Instant cutoff,
            Pageable pageable
    );

    long countByStatus(OrderStatus status);

    long countByCustomerId(UUID customerId);

    boolean existsByCustomerIdAndStatusNotIn(UUID customerId, Collection<OrderStatus> statuses);

    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE (o.paymentMethod <> :codMethod AND o.status IN :statuses)
               OR (o.paymentMethod = :codMethod AND o.status = :codPaidStatus)
            """)
    BigDecimal sumRecognizedPaidRevenue(
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("codMethod") String codMethod,
            @Param("codPaidStatus") OrderStatus codPaidStatus
    );

    @Query("""
            SELECT o.status, COUNT(o)
            FROM Order o
            WHERE o.createdAt >= :start
              AND o.createdAt < :end
            GROUP BY o.status
            """)
    List<Object[]> countOrdersGroupedByStatusBetween(
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
            SELECT COALESCE(SUM(o.totalAmount), 0)
            FROM Order o
            WHERE ((o.paymentMethod <> :codMethod AND o.status IN :statuses)
               OR (o.paymentMethod = :codMethod AND o.status = :codPaidStatus))
              AND o.createdAt >= :start
              AND o.createdAt < :end
            """)
    BigDecimal sumRecognizedPaidRevenueBetween(
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("codMethod") String codMethod,
            @Param("codPaidStatus") OrderStatus codPaidStatus,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
            SELECT COUNT(o)
            FROM Order o
            WHERE ((o.paymentMethod <> :codMethod AND o.status IN :statuses)
               OR (o.paymentMethod = :codMethod AND o.status = :codPaidStatus))
              AND o.createdAt >= :start
              AND o.createdAt < :end
            """)
    long countRecognizedPaidOrdersBetween(
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("codMethod") String codMethod,
            @Param("codPaidStatus") OrderStatus codPaidStatus,
            @Param("start") Instant start,
            @Param("end") Instant end
    );

    @Query("""
            SELECT o.createdAt, o.totalAmount
            FROM Order o
            WHERE ((o.paymentMethod <> :codMethod AND o.status IN :statuses)
               OR (o.paymentMethod = :codMethod AND o.status = :codPaidStatus))
              AND o.createdAt >= :start
              AND o.createdAt < :end
            ORDER BY o.createdAt ASC
            """)
    List<Object[]> findRecognizedPaidOrderTimestampsAndTotalsBetween(
            @Param("statuses") Collection<OrderStatus> statuses,
            @Param("codMethod") String codMethod,
            @Param("codPaidStatus") OrderStatus codPaidStatus,
            @Param("start") Instant start,
            @Param("end") Instant end
    );
}
