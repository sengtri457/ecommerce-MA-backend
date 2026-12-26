package com.ma.backend.modules.order.service.impl;

import com.ma.backend.common.exception.BadRequestException;
import com.ma.backend.modules.catalog.repository.ProductVariantRepository;
import com.ma.backend.modules.order.dto.response.AdminCommerceSummaryResponse;
import com.ma.backend.modules.order.dto.response.AdminSalesAnalyticsResponse;
import com.ma.backend.modules.order.dto.response.DailySalesPointResponse;
import com.ma.backend.modules.order.dto.response.TopProductSalesResponse;
import com.ma.backend.modules.order.enums.OrderStatus;
import com.ma.backend.modules.order.repository.OrderItemRepository;
import com.ma.backend.modules.order.repository.OrderRepository;
import com.ma.backend.modules.order.service.AdminDashboardService;
import com.ma.backend.modules.payment.enums.PaymentMethod;
import com.ma.backend.modules.payment.enums.RefundStatus;
import com.ma.backend.modules.payment.repository.RefundRequestRepository;
import com.ma.backend.modules.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Service
@RequiredArgsConstructor
public class AdminDashboardServiceImpl implements AdminDashboardService {

    public static final String DEFAULT_TIMEZONE = "Asia/Phnom_Penh";
    private static final int DEFAULT_RANGE_DAYS = 29;
    private static final int MAX_RANGE_DAYS = 366;
    private static final int MAX_TOP_PRODUCTS_LIMIT = 50;

    private static final Set<OrderStatus> RECOGNIZED_PAID_STATUSES = EnumSet.of(
            OrderStatus.PAID,
            OrderStatus.PROCESSING,
            OrderStatus.READY_FOR_PICKUP,
            OrderStatus.DISPATCHED,
            OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.DELIVERED
    );
    private static final String COD_PAYMENT_METHOD = PaymentMethod.CASH_ON_DELIVERY.name();
    private static final OrderStatus COD_RECOGNIZED_PAID_STATUS = OrderStatus.DELIVERED;

    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final RefundRequestRepository refundRequestRepository;
    private final ProductVariantRepository productVariantRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public AdminCommerceSummaryResponse getCommerceSummary(int lowStockThreshold) {
        if (lowStockThreshold < 0) {
            throw new BadRequestException("Low stock threshold must be zero or positive.");
        }

        BigDecimal grossPaidRevenue = zeroIfNull(
                orderRepository.sumRecognizedPaidRevenue(
                        RECOGNIZED_PAID_STATUSES, COD_PAYMENT_METHOD, COD_RECOGNIZED_PAID_STATUS
                )
        );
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

    @Override
    @Transactional(readOnly = true)
    public AdminSalesAnalyticsResponse getSalesAnalytics(LocalDate from, LocalDate to, String timezone) {
        AnalyticsWindow window = resolveWindow(from, to, timezone);

        Map<String, Long> statusCounts = new LinkedHashMap<>();
        for (OrderStatus status : OrderStatus.values()) {
            statusCounts.put(status.name(), 0L);
        }

        long totalOrders = 0L;
        for (Object[] row : orderRepository.countOrdersGroupedByStatusBetween(window.start(), window.end())) {
            if (row == null || row.length < 2 || row[0] == null || row[1] == null) {
                continue;
            }
            String statusKey = row[0] instanceof OrderStatus os ? os.name() : row[0].toString();
            long count = toLong(row[1]);
            statusCounts.put(statusKey, count);
            totalOrders += count;
        }

        long paidOrders = orderRepository.countRecognizedPaidOrdersBetween(
                RECOGNIZED_PAID_STATUSES, COD_PAYMENT_METHOD, COD_RECOGNIZED_PAID_STATUS,
                window.start(), window.end()
        );
        BigDecimal grossSales = zeroIfNull(
                orderRepository.sumRecognizedPaidRevenueBetween(
                        RECOGNIZED_PAID_STATUSES, COD_PAYMENT_METHOD, COD_RECOGNIZED_PAID_STATUS,
                        window.start(), window.end()
                )
        );
        BigDecimal completedRefundAmount = zeroIfNull(
                refundRequestRepository.sumCompletedRefundAmountBetween(window.start(), window.end())
        );
        BigDecimal netSales = grossSales.subtract(completedRefundAmount).setScale(2, RoundingMode.HALF_UP);
        BigDecimal averageOrderValue = paidOrders > 0
                ? grossSales.divide(BigDecimal.valueOf(paidOrders), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        Map<LocalDate, DailyAccumulator> dailyBuckets = new TreeMap<>();
        for (Object[] row : orderRepository.findRecognizedPaidOrderTimestampsAndTotalsBetween(
                RECOGNIZED_PAID_STATUSES, COD_PAYMENT_METHOD, COD_RECOGNIZED_PAID_STATUS,
                window.start(), window.end()
        )) {
            if (row == null || row.length < 2 || !(row[0] instanceof Instant createdAt)) {
                continue;
            }
            LocalDate day = createdAt.atZone(window.zoneId()).toLocalDate();
            BigDecimal amount = toBigDecimal(row[1]);
            dailyBuckets.computeIfAbsent(day, ignored -> new DailyAccumulator()).add(amount);
        }

        List<DailySalesPointResponse> dailySales = new ArrayList<>(dailyBuckets.size());
        for (Map.Entry<LocalDate, DailyAccumulator> entry : dailyBuckets.entrySet()) {
            DailyAccumulator acc = entry.getValue();
            dailySales.add(DailySalesPointResponse.builder()
                    .date(entry.getKey())
                    .paidOrderCount(acc.count)
                    .grossSales(acc.total.setScale(2, RoundingMode.HALF_UP))
                    .build());
        }

        return AdminSalesAnalyticsResponse.builder()
                .from(window.from())
                .to(window.to())
                .timezone(window.zoneId().getId())
                .grossSales(grossSales)
                .completedRefundAmount(completedRefundAmount)
                .netSales(netSales)
                .totalOrders(totalOrders)
                .paidOrders(paidOrders)
                .cancelledOrders(statusCounts.getOrDefault(OrderStatus.CANCELLED.name(), 0L))
                .refundedOrders(statusCounts.getOrDefault(OrderStatus.REFUNDED.name(), 0L))
                .averageOrderValue(averageOrderValue)
                .orderStatusCounts(statusCounts)
                .dailySales(dailySales)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public List<TopProductSalesResponse> getTopProducts(LocalDate from, LocalDate to, String timezone, int limit) {
        if (limit < 1 || limit > MAX_TOP_PRODUCTS_LIMIT) {
            throw new BadRequestException("Limit must be between 1 and " + MAX_TOP_PRODUCTS_LIMIT + ".");
        }
        AnalyticsWindow window = resolveWindow(from, to, timezone);

        List<Object[]> rows = orderItemRepository.findTopSellingProducts(
                RECOGNIZED_PAID_STATUSES,
                COD_PAYMENT_METHOD,
                COD_RECOGNIZED_PAID_STATUS,
                window.start(),
                window.end(),
                PageRequest.of(0, limit)
        );
        List<TopProductSalesResponse> results = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            if (row == null || row.length < 6 || row[0] == null) {
                continue;
            }
            results.add(TopProductSalesResponse.builder()
                    .productId(((Number) row[0]).intValue())
                    .title(row[1] != null ? row[1].toString() : null)
                    .brand(row[2] != null ? row[2].toString() : null)
                    .unitsSold(toLong(row[3]))
                    .grossRevenue(toBigDecimal(row[4]))
                    .orderCount(toLong(row[5]))
                    .build());
        }
        return results;
    }

    private AnalyticsWindow resolveWindow(LocalDate from, LocalDate to, String timezone) {
        String zoneInput = StringUtils.hasText(timezone) ? timezone.trim() : DEFAULT_TIMEZONE;
        ZoneId zoneId;
        try {
            zoneId = ZoneId.of(zoneInput);
        } catch (DateTimeException ex) {
            throw new BadRequestException("Invalid timezone: " + zoneInput);
        }

        LocalDate resolvedTo = to;
        LocalDate resolvedFrom = from;
        if (resolvedFrom == null && resolvedTo == null) {
            resolvedTo = LocalDate.now(zoneId);
            resolvedFrom = resolvedTo.minusDays(DEFAULT_RANGE_DAYS);
        } else if (resolvedFrom == null) {
            resolvedFrom = resolvedTo.minusDays(DEFAULT_RANGE_DAYS);
        } else if (resolvedTo == null) {
            resolvedTo = resolvedFrom.plusDays(DEFAULT_RANGE_DAYS);
        }

        if (resolvedFrom.isAfter(resolvedTo)) {
            throw new BadRequestException("'from' date must not be after 'to' date.");
        }
        if (ChronoUnit.DAYS.between(resolvedFrom, resolvedTo) > MAX_RANGE_DAYS) {
            throw new BadRequestException("Date range must not exceed " + MAX_RANGE_DAYS + " days.");
        }

        Instant start = resolvedFrom.atStartOfDay(zoneId).toInstant();
        Instant end = resolvedTo.plusDays(1).atStartOfDay(zoneId).toInstant();
        return new AnalyticsWindow(resolvedFrom, resolvedTo, zoneId, start, end);
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return (value != null ? value : BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof BigDecimal bd) {
            return bd.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        return new BigDecimal(value.toString()).setScale(2, RoundingMode.HALF_UP);
    }

    private record AnalyticsWindow(LocalDate from, LocalDate to, ZoneId zoneId, Instant start, Instant end) {
    }

    private static final class DailyAccumulator {
        private long count;
        private BigDecimal total = BigDecimal.ZERO;

        private void add(BigDecimal amount) {
            this.count++;
            this.total = this.total.add(amount);
        }
    }
}
