package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDashboardServiceImplTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private RefundRequestRepository refundRequestRepository;
    @Mock
    private ProductVariantRepository productVariantRepository;
    @Mock
    private UserRepository userRepository;

    private AdminDashboardServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AdminDashboardServiceImpl(
                orderRepository,
                refundRequestRepository,
                productVariantRepository,
                userRepository
        );
    }

    @Test
    void getCommerceSummaryAggregatesOrdersRefundsStockAndUsers() {
        when(orderRepository.count()).thenReturn(10L);
        when(orderRepository.countByStatus(OrderStatus.PAYMENT_PENDING)).thenReturn(2L);
        when(orderRepository.countByStatus(OrderStatus.PAID)).thenReturn(5L);
        when(orderRepository.countByStatus(OrderStatus.CANCELLED)).thenReturn(1L);
        when(orderRepository.countByStatus(OrderStatus.REFUNDED)).thenReturn(2L);
        when(orderRepository.sumTotalAmountByStatusIn(anyCollection())).thenReturn(new BigDecimal("540.00"));
        when(refundRequestRepository.sumCompletedRefundAmount()).thenReturn(new BigDecimal("120.00"));
        when(refundRequestRepository.countByStatus(RefundStatus.REQUESTED)).thenReturn(1L);
        when(refundRequestRepository.countByStatus(RefundStatus.APPROVED)).thenReturn(0L);
        when(productVariantRepository.countLowStockActiveVariants(5)).thenReturn(3L);
        when(userRepository.count()).thenReturn(4L);

        AdminCommerceSummaryResponse summary = service.getCommerceSummary(5);

        assertEquals(10L, summary.getTotalOrders());
        assertEquals(2L, summary.getRefundedOrders());
        assertEquals(new BigDecimal("540.00"), summary.getGrossPaidRevenue());
        assertEquals(new BigDecimal("120.00"), summary.getCompletedRefundAmount());
        assertEquals(1L, summary.getPendingRefundRequests());
        assertEquals(3L, summary.getLowStockVariantCount());
        assertEquals(4L, summary.getTotalUsers());
    }

    @Test
    void getCommerceSummaryRejectsNegativeLowStockThreshold() {
        assertThrows(BadRequestException.class, () -> service.getCommerceSummary(-1));
    }
}
