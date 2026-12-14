package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.service.AdminDashboardService;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    private static final Set<OrderStatus> RECOGNIZED_PAID_STATUSES = EnumSet.of(
            OrderStatus.PAID,
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.DISPATCHED,
            OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.DELIVERED
    );

    private final OrderRepository orderRepository;
    private final RefundRequestRepository refundRequestRepository;
    private final ProductVariantRepository productVariantRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public AdminCommerceSummaryResponse getCommerceSummary(int lowStockThreshold) {
        if (lowStockThreshold < 0) {
            throw new BadRequestException("Low stock threshold must be zero or positive.");
        }

        BigDecimal grossPaidRevenue = zeroIfNull(orderRepository.sumTotalAmountByStatusIn(RECOGNIZED_PAID_STATUSES));
        BigDecimal refundedAmount = zeroIfNull(refundRequestRepository.sumCompletedRefundAmount());

        return AdminCommerceSummaryResponse.builder()
                .totalOrders(orderRepository.count())
                .paymentPendingOrders(orderRepository.countByStatus(OrderStatus.PAYMENT_PENDING))
                .paidOrders(orderRepository.countByStatus(OrderStatus.PAID))
                .cancelledOrders(orderRepository.countByStatus(OrderStatus.CANCELLED))
                .refundedOrders(orderRepository.countByStatus(OrderStatus.REFUNDED))
                .grossPaidRevenue(grossPaidRevenue)
                .completedRefundAmount(refundedAmount)
                .pendingRefundRequests(refundRequestRepository.countByStatus(RefundStatus.REQUESTED))
                .approvedRefundRequests(refundRequestRepository.countByStatus(RefundStatus.APPROVED))
                .lowStockVariantCount(productVariantRepository.countLowStockActiveVariants(lowStockThreshold))
                .lowStockThreshold(lowStockThreshold)
                .totalUsers(userRepository.count())
                .build();
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }
}
