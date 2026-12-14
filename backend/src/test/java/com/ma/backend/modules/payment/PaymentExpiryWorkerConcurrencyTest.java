package com.ma.backend.modules.payment;

import com.ma.backend.modules.inventory.dto.ReservationItemCommand;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
import com.ma.backend.modules.payment.dto.PaymentExpiryRunSummary;
import com.ma.backend.modules.payment.service.PaymentExpiryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
class PaymentExpiryWorkerConcurrencyTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private InventoryReservationService reservationService;

    @Autowired
    private PaymentExpiryService paymentExpiryService;

    private UUID userId;
    private UUID variantId;

    @BeforeEach
    void setUpSchemaAndCatalog() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("sql/payment-expiry-schema.sql")
        );
        populator.execute(dataSource);

        userId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID subId = UUID.randomUUID();
        variantId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, tier, role, is_active) VALUES (?, ?, 'Member', 'ROLE_CUSTOMER', TRUE)",
                userId, "expiry@test.com"
        );
        jdbcTemplate.update("INSERT INTO departments (id, slug, name, display_order) VALUES (?, 'women', 'Women', 1)", deptId);
        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'coats', 'Coats', 1)", catId, deptId);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'trench', 'Trench')", subId, catId);
        jdbcTemplate.update(
                "INSERT INTO products (id, uuid_id, subcategory_id, title, brand, base_price, original_price, is_active) VALUES (1, ?, ?, 'Trench Coat', 'MA', 100.00, 120.00, TRUE)",
                UUID.randomUUID(), subId
        );
        jdbcTemplate.update(
                "INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active) VALUES (?, 1, 'MA-EXP-M', 'Noir', '#111111', 'M', 10, TRUE)",
                variantId
        );
    }

    @AfterEach
    void cleanUpSchema() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS payment_status_history");
        jdbcTemplate.execute("DROP TABLE IF EXISTS payment_transactions");
        jdbcTemplate.execute("DROP TABLE IF EXISTS inventory_reservations");
        jdbcTemplate.execute("DROP TABLE IF EXISTS order_status_history");
        jdbcTemplate.execute("DROP TABLE IF EXISTS order_items");
        jdbcTemplate.execute("DROP TABLE IF EXISTS orders");
        jdbcTemplate.execute("DROP TABLE IF EXISTS product_variants");
        jdbcTemplate.execute("DROP TABLE IF EXISTS products");
        jdbcTemplate.execute("DROP TABLE IF EXISTS subcategories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS categories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS departments");
        jdbcTemplate.execute("DROP TABLE IF EXISTS users");
    }

    @Test
    void concurrentWorkersExpireOverdueOrderAndRestoreStockExactlyOnce() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant expiredAt = Instant.now().minusSeconds(120);

        insertOrder(orderId, "MA-EXP-1001", "PAYMENT_PENDING", expiredAt);
        insertPayment(paymentId, orderId, "PENDING", expiredAt);

        reservationService.reserveStock(
                "res-concurrent-expiry",
                userId,
                orderId,
                List.of(new ReservationItemCommand(variantId, 3)),
                Duration.ofMinutes(15)
        );
        jdbcTemplate.update(
                "UPDATE inventory_reservations SET expires_at = ? WHERE order_id = ?",
                Timestamp.from(expiredAt),
                orderId
        );
        assertEquals(7, currentStock());

        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger totalExpired = new AtomicInteger();

        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                tasks.add(() -> {
                    ready.countDown();
                    start.await();
                    PaymentExpiryRunSummary summary = paymentExpiryService.processExpiredOrders(Instant.now());
                    totalExpired.addAndGet(summary.ordersExpired());
                    return null;
                });
            }

            List<Future<Void>> futures = new ArrayList<>();
            for (Callable<Void> task : tasks) {
                futures.add(executor.submit(task));
            }
            ready.await();
            start.countDown();
            for (Future<Void> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdownNow();
        }

        assertEquals(1, totalExpired.get(), "Exactly one worker instance must expire the order");
        assertEquals(10, currentStock(), "Stock must be restored once with zero double-restock");
        assertEquals("CANCELLED", jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, orderId));
        assertEquals("EXPIRED", jdbcTemplate.queryForObject("SELECT status FROM payment_transactions WHERE id = ?", String.class, paymentId));
        assertEquals("EXPIRED", jdbcTemplate.queryForObject("SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, orderId));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM order_status_history WHERE order_id = ? AND to_status = 'CANCELLED'", Integer.class, orderId));
        assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM payment_status_history WHERE payment_id = ? AND to_status = 'EXPIRED'", Integer.class, paymentId));
    }

    @Test
    void paidAndNonExpiredOrdersAreNeverExpired() {
        UUID paidOrderId = UUID.randomUUID();
        UUID paidPaymentId = UUID.randomUUID();
        UUID futureOrderId = UUID.randomUUID();
        UUID futurePaymentId = UUID.randomUUID();
        Instant expiredAt = Instant.now().minusSeconds(120);
        Instant futureAt = Instant.now().plusSeconds(600);

        insertOrder(paidOrderId, "MA-PAID-1002", "PAID", expiredAt);
        insertPayment(paidPaymentId, paidOrderId, "PAID", expiredAt);
        reservationService.reserveStock(
                "res-paid-order",
                userId,
                paidOrderId,
                List.of(new ReservationItemCommand(variantId, 2)),
                Duration.ofMinutes(15)
        );
        reservationService.consumeByOrderId(paidOrderId);

        insertOrder(futureOrderId, "MA-FUT-1003", "PAYMENT_PENDING", futureAt);
        insertPayment(futurePaymentId, futureOrderId, "PENDING", futureAt);
        reservationService.reserveStock(
                "res-future-order",
                userId,
                futureOrderId,
                List.of(new ReservationItemCommand(variantId, 2)),
                Duration.ofMinutes(15)
        );
        assertEquals(6, currentStock());

        PaymentExpiryRunSummary summary = paymentExpiryService.processExpiredOrders(Instant.now());

        assertEquals(0, summary.ordersExpired());
        assertEquals(6, currentStock());
        assertEquals("PAID", jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, paidOrderId));
        assertEquals("PAYMENT_PENDING", jdbcTemplate.queryForObject("SELECT status FROM orders WHERE id = ?", String.class, futureOrderId));
        assertEquals("CONSUMED", jdbcTemplate.queryForObject("SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, paidOrderId));
        assertEquals("ACTIVE", jdbcTemplate.queryForObject("SELECT status FROM inventory_reservations WHERE order_id = ?", String.class, futureOrderId));
    }

    @Test
    void repeatedWorkerRunsAreFullyIdempotent() {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        Instant expiredAt = Instant.now().minusSeconds(120);

        insertOrder(orderId, "MA-IDEM-1004", "PAYMENT_PENDING", expiredAt);
        insertPayment(paymentId, orderId, "PENDING", expiredAt);
        reservationService.reserveStock(
                "res-idempotent-expiry",
                userId,
                orderId,
                List.of(new ReservationItemCommand(variantId, 4)),
                Duration.ofMinutes(15)
        );
        jdbcTemplate.update(
                "UPDATE inventory_reservations SET expires_at = ? WHERE order_id = ?",
                Timestamp.from(expiredAt),
                orderId
        );

        PaymentExpiryRunSummary firstRun = paymentExpiryService.processExpiredOrders(Instant.now());
        PaymentExpiryRunSummary secondRun = paymentExpiryService.processExpiredOrders(Instant.now());

        assertEquals(1, firstRun.ordersExpired());
        assertEquals(0, secondRun.ordersExpired());
        assertEquals(10, currentStock());
    }

    private void insertOrder(UUID orderId, String orderNumber, String status, Instant khqrExpiresAt) {
        jdbcTemplate.update(
                """
                INSERT INTO orders (id, order_number, customer_id, status, subtotal, shipping_fee, discount_amount,
                    total_amount, recipient_name, recipient_phone, shipping_street, shipping_city, shipping_country,
                    payment_method, payment_currency, exchange_rate, khqr_expires_at)
                VALUES (?, ?, ?, ?, 100.00, 0.00, 0.00, 100.00, 'Sok Dara', '+85512345678',
                    'Street 271', 'Phnom Penh', 'Cambodia', 'BAKONG_KHQR', 'USD', 4100.00, ?)
                """,
                orderId, orderNumber, userId, status, Timestamp.from(khqrExpiresAt)
        );
    }

    private void insertPayment(UUID paymentId, UUID orderId, String status, Instant expiresAt) {
        jdbcTemplate.update(
                """
                INSERT INTO payment_transactions (id, order_id, provider, status, amount, currency, exchange_rate,
                    merchant_account_id, bill_number, khqr_payload, khqr_md5, expires_at)
                VALUES (?, ?, 'BAKONG_KHQR', ?, 100.00, 'USD', 4100.00, 'ma_atelier@bkrt',
                    ?, '000201...', ?, ?)
                """,
                paymentId, orderId, status, orderId.toString().substring(0, 12),
                UUID.randomUUID().toString().replace("-", ""), Timestamp.from(expiresAt)
        );
    }

    private int currentStock() {
        Integer stock = jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantId
        );
        return stock != null ? stock : 0;
    }
}
