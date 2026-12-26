package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.dto.response.AdminSalesAnalyticsResponse;
import com.ma.backend.modules.order.dto.response.TopProductSalesResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderItemRepository;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminDashboardServiceImplTest {

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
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
                orderItemRepository,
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
        when(orderRepository.sumRecognizedPaidRevenue(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED)
        )).thenReturn(new BigDecimal("540.00"));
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

    @Test
    void getSalesAnalyticsComputesFormulasAndRespectsPhnomPenhBoundaries() {
        LocalDate from = LocalDate.of(2026, 12, 10);
        LocalDate to = LocalDate.of(2026, 12, 11);
        Instant expectedStart = Instant.parse("2026-12-09T17:00:00Z"); // 2026-12-10 00:00 UTC+7
        Instant expectedEnd = Instant.parse("2026-12-11T17:00:00Z");   // 2026-12-12 00:00 UTC+7

        when(orderRepository.countOrdersGroupedByStatusBetween(expectedStart, expectedEnd)).thenReturn(List.of(
                new Object[]{OrderStatus.PAID, 2L},
                new Object[]{OrderStatus.CANCELLED, 1L},
                new Object[]{OrderStatus.REFUNDED, 1L}
        ));
        when(orderRepository.countRecognizedPaidOrdersBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(2L);
        when(orderRepository.sumRecognizedPaidRevenueBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(new BigDecimal("250.00"));
        when(refundRequestRepository.sumCompletedRefundAmountBetween(expectedStart, expectedEnd))
                .thenReturn(new BigDecimal("50.00"));
        when(orderRepository.findRecognizedPaidOrderTimestampsAndTotalsBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(List.of(
                        new Object[]{Instant.parse("2026-12-09T17:30:00Z"), new BigDecimal("100.00")}, // Dec 10 00:30 UTC+7
                        new Object[]{Instant.parse("2026-12-11T16:59:59Z"), new BigDecimal("150.00")}  // Dec 11 23:59 UTC+7
                ));

        AdminSalesAnalyticsResponse analytics = service.getSalesAnalytics(from, to, "Asia/Phnom_Penh");

        assertEquals(new BigDecimal("250.00"), analytics.getGrossSales());
        assertEquals(new BigDecimal("50.00"), analytics.getCompletedRefundAmount());
        assertEquals(new BigDecimal("200.00"), analytics.getNetSales());
        assertEquals(4L, analytics.getTotalOrders());
        assertEquals(2L, analytics.getPaidOrders());
        assertEquals(new BigDecimal("125.00"), analytics.getAverageOrderValue());
        assertEquals(2, analytics.getDailySales().size());
        assertEquals(LocalDate.of(2026, 12, 10), analytics.getDailySales().get(0).getDate());
        assertEquals(LocalDate.of(2026, 12, 11), analytics.getDailySales().get(1).getDate());
    }

    @Test
    void getSalesAnalyticsAndTopProductsHandleEmptyDatasetsAndInvalidInputs() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        LocalDate to = LocalDate.of(2026, 12, 2);

        when(orderRepository.countOrdersGroupedByStatusBetween(any(), any())).thenReturn(List.of());
        when(orderRepository.countRecognizedPaidOrdersBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED), any(), any()
        )).thenReturn(0L);
        when(orderRepository.sumRecognizedPaidRevenueBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED), any(), any()
        )).thenReturn(BigDecimal.ZERO);
        when(refundRequestRepository.sumCompletedRefundAmountBetween(any(), any())).thenReturn(BigDecimal.ZERO);
        when(orderRepository.findRecognizedPaidOrderTimestampsAndTotalsBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED), any(), any()
        )).thenReturn(List.of());

        AdminSalesAnalyticsResponse empty = service.getSalesAnalytics(from, to, "UTC");
        assertEquals(new BigDecimal("0.00"), empty.getGrossSales());
        assertEquals(new BigDecimal("0.00"), empty.getNetSales());
        assertEquals(new BigDecimal("0.00"), empty.getAverageOrderValue());
        assertTrue(empty.getDailySales().isEmpty());

        when(orderItemRepository.findTopSellingProducts(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED), any(), any(), any()
        )).thenReturn(List.of());
        List<TopProductSalesResponse> topEmpty = service.getTopProducts(from, to, "UTC", 5);
        assertTrue(topEmpty.isEmpty());
        verify(orderItemRepository).findTopSellingProducts(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED), any(), any(), any()
        );

        assertThrows(BadRequestException.class, () -> service.getSalesAnalytics(to, from, "UTC"));
        assertThrows(BadRequestException.class, () -> service.getSalesAnalytics(from, to, "Mars/Olympus"));
        assertThrows(BadRequestException.class, () -> service.getTopProducts(from, to, "UTC", 0));
    }

    @Test
    void getSalesAnalyticsCountsUncollectedCodOrdersInStatusCountsWithoutCountingAsPaidRevenue() {
        LocalDate from = LocalDate.of(2026, 12, 10);
        LocalDate to = LocalDate.of(2026, 12, 10);
        Instant expectedStart = Instant.parse("2026-12-09T17:00:00Z");
        Instant expectedEnd = Instant.parse("2026-12-10T17:00:00Z");

        when(orderRepository.countOrdersGroupedByStatusBetween(expectedStart, expectedEnd)).thenReturn(List.of(
                new Object[]{OrderStatus.PROCESSING, 2L},
                new Object[]{OrderStatus.DELIVERED, 1L}
        ));
        when(orderRepository.countRecognizedPaidOrdersBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(1L);
        when(orderRepository.sumRecognizedPaidRevenueBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(new BigDecimal("100.00"));
        when(refundRequestRepository.sumCompletedRefundAmountBetween(expectedStart, expectedEnd))
                .thenReturn(BigDecimal.ZERO);
        when(orderRepository.findRecognizedPaidOrderTimestampsAndTotalsBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        )).thenReturn(Collections.singletonList(
                new Object[]{Instant.parse("2026-12-10T03:00:00Z"), new BigDecimal("100.00")}
        ));

        AdminSalesAnalyticsResponse analytics = service.getSalesAnalytics(from, to, "Asia/Phnom_Penh");

        assertEquals(3L, analytics.getTotalOrders());
        assertEquals(2L, analytics.getOrderStatusCounts().get(OrderStatus.PROCESSING.name()));
        assertEquals(1L, analytics.getOrderStatusCounts().get(OrderStatus.DELIVERED.name()));
        assertEquals(1L, analytics.getPaidOrders());
        assertEquals(new BigDecimal("100.00"), analytics.getGrossSales());
        assertEquals(new BigDecimal("100.00"), analytics.getAverageOrderValue());

        verify(orderRepository).countRecognizedPaidOrdersBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        );
        verify(orderRepository).sumRecognizedPaidRevenueBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        );
        verify(orderRepository).findRecognizedPaidOrderTimestampsAndTotalsBetween(
                anyCollection(), eq(PaymentMethod.CASH_ON_DELIVERY.name()), eq(OrderStatus.DELIVERED),
                eq(expectedStart), eq(expectedEnd)
        );
    }
}
