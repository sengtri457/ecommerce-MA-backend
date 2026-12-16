package com.ma.backend.modules.order.repository;

import com.ma.backend.modules.order.entity.OrderItem;
import com.ma.backend.modules.order.enums.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    List<OrderItem> findByOrderId(UUID orderId);

    @Query("""
            SELECT CASE WHEN COUNT(oi) > 0 THEN true ELSE false END
            FROM OrderItem oi
            WHERE oi.order.customer.id = :customerId
              AND oi.product.id = :productId
              AND oi.order.status IN :eligibleStatuses
            """)
    boolean existsPurchasedProductByCustomerAndOrderStatuses(
            @Param("customerId") UUID customerId,
            @Param("productId") Integer productId,
            @Param("eligibleStatuses") Collection<OrderStatus> eligibleStatuses
    );

    @Query("""
            SELECT DISTINCT oi.order.customer.id
            FROM OrderItem oi
            WHERE oi.product.id = :productId
              AND oi.order.customer.id IN :customerIds
              AND oi.order.status IN :eligibleStatuses
            """)
    Set<UUID> findPurchasedCustomerIdsForProduct(
            @Param("productId") Integer productId,
            @Param("customerIds") Collection<UUID> customerIds,
            @Param("eligibleStatuses") Collection<OrderStatus> eligibleStatuses
    );
}
