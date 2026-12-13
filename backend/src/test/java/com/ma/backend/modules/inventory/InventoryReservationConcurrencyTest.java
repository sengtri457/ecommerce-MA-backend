package com.ma.backend.modules.inventory;

import com.ma.backend.common.exception.ConflictException;
import com.ma.backend.modules.inventory.dto.InventoryReservationSummary;
import com.ma.backend.modules.inventory.dto.ReservationItemCommand;
import com.ma.backend.modules.inventory.enums.ReservationStatus;
import com.ma.backend.modules.inventory.service.InventoryReservationService;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
class InventoryReservationConcurrencyTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private InventoryReservationService reservationService;

    private UUID userId;
    private UUID variantAId;
    private UUID variantBId;

    @BeforeEach
    void setUpSchemaAndSeed() {
        ResourceDatabasePopulator populator = new ResourceDatabasePopulator(
                new ClassPathResource("sql/inventory-concurrency-schema.sql")
        );
        populator.execute(dataSource);

        userId = UUID.randomUUID();
        UUID deptId = UUID.randomUUID();
        UUID catId = UUID.randomUUID();
        UUID subId = UUID.randomUUID();
        variantAId = UUID.randomUUID();
        variantBId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, tier, role, is_active) VALUES (?, ?, 'Member', 'ROLE_CUSTOMER', TRUE)",
                userId, "concurrent@test.com"
        );
        jdbcTemplate.update("INSERT INTO departments (id, slug, name, display_order) VALUES (?, 'women', 'Women', 1)", deptId);
        jdbcTemplate.update("INSERT INTO categories (id, department_id, slug, name, display_order) VALUES (?, ?, 'coats', 'Coats', 1)", catId, deptId);
        jdbcTemplate.update("INSERT INTO subcategories (id, category_id, slug, name) VALUES (?, ?, 'trench', 'Trench')", subId, catId);
        jdbcTemplate.update(
                "INSERT INTO products (id, uuid_id, subcategory_id, title, brand, base_price, original_price, is_active) VALUES (1, ?, ?, 'Trench Coat', 'MA', 200.00, 220.00, TRUE)",
                UUID.randomUUID(), subId
        );
        jdbcTemplate.update(
                "INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active) VALUES (?, 1, 'MA-TRENCH-M', 'Noir', '#111111', 'M', 5, TRUE)",
                variantAId
        );
        jdbcTemplate.update(
                "INSERT INTO product_variants (id, product_id, sku, color_name, color_hex, size, stock_quantity, is_active) VALUES (?, 1, 'MA-TRENCH-L', 'Noir', '#111111', 'L', 1, TRUE)",
                variantBId
        );
    }

    @AfterEach
    void cleanUpSchema() {
        jdbcTemplate.execute("DROP TABLE IF EXISTS inventory_reservations");
        jdbcTemplate.execute("DROP TABLE IF EXISTS product_variants");
        jdbcTemplate.execute("DROP TABLE IF EXISTS products");
        jdbcTemplate.execute("DROP TABLE IF EXISTS subcategories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS categories");
        jdbcTemplate.execute("DROP TABLE IF EXISTS departments");
        jdbcTemplate.execute("DROP TABLE IF EXISTS users");
    }

    @Test
    void concurrentReservationsNeverOversellOrMakeStockNegative() throws Exception {
        int threads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final String key = "concurrent-order-" + i;
                tasks.add(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        reservationService.reserveStock(
                                key,
                                userId,
                                null,
                                List.of(new ReservationItemCommand(variantAId, 2)),
                                Duration.ofMinutes(15)
                        );
                        successes.incrementAndGet();
                    } catch (ConflictException ex) {
                        conflicts.incrementAndGet();
                    }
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

        assertEquals(2, successes.get(), "Only 2 reservations of qty=2 should succeed for stock=5");
        assertEquals(8, conflicts.get());

        Integer remainingStock = jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantAId
        );
        Integer reservedTotal = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM inventory_reservations WHERE variant_id = ? AND status = 'ACTIVE'",
                Integer.class,
                variantAId
        );

        assertEquals(1, remainingStock);
        assertEquals(4, reservedTotal);
    }

    @Test
    void multiItemReservationRollsBackCompletelyWhenSecondVariantHasInsufficientStock() {
        assertThrows(ConflictException.class, () -> reservationService.reserveStock(
                "rollback-key",
                userId,
                null,
                List.of(
                        new ReservationItemCommand(variantAId, 2),
                        new ReservationItemCommand(variantBId, 2)
                ),
                Duration.ofMinutes(15)
        ));

        Integer stockA = jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantAId
        );
        Integer resCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM inventory_reservations WHERE reservation_key = 'rollback-key'",
                Integer.class
        );

        assertEquals(5, stockA);
        assertEquals(0, resCount);
    }

    @Test
    void releaseIdempotencyAndExpiryBoundaryRestoreStockExactlyOnce() {
        reservationService.reserveStock(
                "release-key",
                userId,
                null,
                List.of(new ReservationItemCommand(variantAId, 2)),
                Duration.ofMinutes(15)
        );
        assertEquals(3, jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantAId
        ));

        List<InventoryReservationSummary> firstRelease = reservationService.releaseReservations("release-key", "Cancelled");
        List<InventoryReservationSummary> secondRelease = reservationService.releaseReservations("release-key", "Cancelled");
        assertEquals(ReservationStatus.RELEASED, firstRelease.getFirst().status());
        assertEquals(ReservationStatus.RELEASED, secondRelease.getFirst().status());
        assertEquals(5, jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantAId
        ));

        reservationService.reserveStock(
                "expiry-key",
                userId,
                null,
                List.of(new ReservationItemCommand(variantAId, 3)),
                Duration.ofMinutes(15)
        );
        jdbcTemplate.update(
                "UPDATE inventory_reservations SET expires_at = ? WHERE reservation_key = 'expiry-key'",
                Timestamp.from(Instant.now().minusSeconds(60))
        );

        int expiredCount = reservationService.expireOverdueReservations();
        assertEquals(1, expiredCount);
        assertEquals(0, reservationService.expireOverdueReservations());
        assertEquals(5, jdbcTemplate.queryForObject(
                "SELECT stock_quantity FROM product_variants WHERE id = ?",
                Integer.class,
                variantAId
        ));
        assertTrue(reservationService.getReservationsByKey("expiry-key").stream()
                .allMatch(r -> r.status() == ReservationStatus.EXPIRED));
    }
}
