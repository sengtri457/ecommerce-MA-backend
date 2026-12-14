# Milestone M3 — Payment (Bakong KHQR & Expiry Worker) Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Deliver Milestone **M3 — Payment** (`#20 [ECOM-009]` Bakong KHQR payment workflow + `#21 [ECOM-010]` payment expiry and inventory release worker) on top of `origin/development` (`a2d124f`) with strict authoritative provider verification, single-mechanism expiry, and zero double-restock or paid-order cancellation races.

**Architecture:** Implement M3 as two sequential, PR-scoped tracks targeting `development`. **Phase A (`#20` / `ECOM-009`)** adds additive migration `V1_6__payment_transactions.sql` (`payment_transactions` + `payment_status_history` with RLS and replay-protection partial unique indexes), a deterministic pure-JDK EMVCo KHQR TLV/CRC16/MD5 generator (`EmvKhqrPayloadGenerator`), an externalized `RestClient` adapter for the official NBC Bakong Open API (`POST /v1/check_transaction_by_md5`) with PII/token redaction, an idempotent `BakongPaymentService` that verifies amount/currency/merchant/reference/transaction uniqueness before calling `OrderService.markOrderPaid`, and customer/admin payment REST endpoints. **Phase B (`#21` / `ECOM-010`)** retires the inactive, legacy `fn_release_expired_khqr_orders()` database function via `V1_7__retire_legacy_khqr_expiry_function.sql` (which otherwise double-restocks alongside `V1_4`'s `inventory_reservations`), adds `InventoryReservationService.expireByOrderId`, hardens `OrderServiceImpl.expireUnpaidOrder` to strictly reject non-`PAYMENT_PENDING` orders, externalizes configurable expiry TTL/grace/retry properties, and ships a multi-instance-safe Spring Boot `PaymentExpiryWorker` with per-order `REQUIRES_NEW` transactions and row-level pessimistic locking.

**Tech Stack:** Java 21, Spring Boot 4.1.2 (Jackson 3 `tools.jackson.databind.ObjectMapper`, `RestClient`, Spring Scheduling, `TransactionTemplate`), Spring Data JPA / Hibernate, PostgreSQL 16 + PostGIS 3.4, Flyway (`V1_6`, `V1_7`), H2 (`MODE=PostgreSQL`) for `@ActiveProfiles("test")`, JUnit 5, Mockito, `MockMvc`, `MockRestServiceServer`, Windows PowerShell 5.1 (`.\mvnw.cmd`).

---

## Repository Inspection Baseline & Pitfalls Found on `development`

Inspected at `origin/development` (`a2d124f` — Merge PR #39 `chore/antislop-code-comments`; Milestones M1 `#12`–`#15` and M2 `#16`–`#19` complete; **100 passing tests**, 6 Flyway migrations `V1`..`V1_5`):

1. **Legacy `fn_release_expired_khqr_orders()` (`V1_1__database_audit_fixes.sql:85-120`) is inactive and broken against `V1_4` & `V1_6`:**
   - Not called anywhere in `backend/src` or `supabase/` (no `pg_cron`, no `@Scheduled`).
   - Directly increments `product_variants.stock_quantity` from `order_items` **without** updating `inventory_reservations` (causing a double-restock bug whenever `InventoryReservationService` runs), ignores `payment_transactions`/`payment_status_history`, does not lock variants in deterministic UUID order, and hardcodes `'15m timeout'`.
   - `backend/scripts/verify-schema.sql:69` currently asserts `'fn_release_expired_khqr_orders'` exists — dropping it in `V1_7` requires updating `verify-schema.sql` in the same PR.
2. **Critical race hazard in `OrderServiceImpl.expireUnpaidOrder()` (`OrderServiceImpl.java:189-204`):**
   - `OrderStatusTransitionPolicy` allows `PAID -> CANCELLED` (for admin cancels), and `expireUnpaidOrder()` only calls `transitionPolicy.assertCanTransition(previous, CANCELLED)` without checking `previous == OrderStatus.PAYMENT_PENDING`.
   - If a payment confirms while an expiry worker holds a stale candidate `orderId`, `expireUnpaidOrder()` could cancel a `PAID` order. Phase B fixes this strictly by requiring `previous == OrderStatus.PAYMENT_PENDING`.
3. **Spring Boot 4.1.2 uses Jackson 3 (`tools.jackson.databind.ObjectMapper`):**
   - Confirmed in `AuthenticationEntryPointHandler.java:11`. Do **not** import `com.fasterxml.jackson.databind.ObjectMapper`.
4. **Official NBC Bakong Open API contract (`ECOM-009` guardrail):**
   - NBC Bakong Open API verifies dynamic KHQR payments via **authoritative server-side pull**: `POST {baseUrl}/v1/check_transaction_by_md5` with `Authorization: Bearer <token>` and `{"md5":"<32-hex>"}`, returning `responseCode` (`0` paid, `1` not found/pending, `3` failed, `6` unauthorized) and `data` (`hash`, `fromAccountId`, `toAccountId`, `currency`, `amount`, `description`, `createdDateMs`, `acknowledgedDateMs`, `externalRef`).
   - Official Bakong Open API does **not** send merchant push webhooks with a standard signature scheme. Do **not** invent webhook signing rules or add a `/api/v1/test/simulate-bakong-payment` bypass endpoint. All verification routes (`GET /api/v1/payments/khqr/status/{orderId}`, `POST /api/v1/payments/khqr/verify/{orderId}`, `POST /api/v1/admin/payments/{orderId}/reconcile`) ignore client-supplied status/amount/txId and verify exclusively through `BakongApiClient.checkTransactionByMd5`.
5. **Strict lock acquisition order (deadlock prevention):**
   - Every service touching orders, payments, reservations, and variants MUST lock in ascending hierarchy: `Order` (`findByIdForUpdate`) -> `PaymentTransaction` (`findByOrderIdForUpdate`) -> `InventoryReservation` (`findByOrderIdForUpdate`) -> `ProductVariant` (`findByIdForUpdate` sorted by `UUID::toString`).
6. **Contract & schema guardrails already enforced by unit tests:**
   - `ApiContractDocumentationTest` requires 100% parity between every `@RestController` in its `CONTROLLERS` list and Section 2 of `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`.
   - `FlywayMigrationVerificationTest` verifies all Flyway versions (`V1`..`V1_7`), RLS on new tables, and JPA column alignment for every entity in `JPA_ENTITIES`.
   - `ProfileConfigurationTest` ensures `application.properties` stays decoupled from Supabase JWT requirements and `BackendApplicationTests` boots under `@ActiveProfiles("test")` with zero live Bakong credentials.
7. **Windows PowerShell 5.1 & Branching Rules:**
   - Never use `&&` or `||` in PowerShell; use `;` and check `$LASTEXITCODE`.
   - Never touch `main` or commit directly to `development`. Always cut feature branches from latest `origin/development` (`a2d124f`+) and open PRs targeting `development`.
   - Keep `antislop-code` comment hygiene active during implementation: no decorative banners, ALL CAPS labels, or obvious line narration — only concise one-line comments for non-obvious locking, security, or protocol invariants.

---

## Phase A — Issue `#20` (`ECOM-009`): Bakong KHQR Payment Workflow

**Feature branch:** `feat/ecom-009-bakong-khqr-payment` (cut from `origin/development` at `a2d124f`+)

Before Task 1, create the clean branch (do not run from inside an unrelated branch without switching):
```powershell
git fetch origin; if ($LASTEXITCODE -ne 0) { exit 1 }
git checkout development; if ($LASTEXITCODE -ne 0) { exit 1 }
git pull --ff-only origin development; if ($LASTEXITCODE -ne 0) { exit 1 }
git checkout -b feat/ecom-009-bakong-khqr-payment; if ($LASTEXITCODE -ne 0) { exit 1 }
```

---

### Task 1: Payment Schema Migration (`V1_6`), Entities, and Repositories

**Files:**
- Create: `backend/src/main/resources/db/migration/V1_6__payment_transactions.sql`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/enums/PaymentStatus.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/entity/PaymentTransaction.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/entity/PaymentStatusHistory.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/repository/PaymentTransactionRepository.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/repository/PaymentStatusHistoryRepository.java`
- Modify: `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`
- Modify: `backend/scripts/verify-schema.sql`

**Step 1: Add failing schema & entity alignment assertions in `FlywayMigrationVerificationTest.java`**

In `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`:
- Import `PaymentStatusHistory` and `PaymentTransaction`.
- Add `PaymentTransaction.class` and `PaymentStatusHistory.class` to `JPA_ENTITIES`.
- Assert `assertTrue(migrations.containsKey("V1_6__payment_transactions.sql"));` in `migrationFilesFollowOrderedFlywayVersioning()`.
- Add test method:
```java
    @Test
    void v16MigrationAddsPaymentTablesRlsAndIndexes() throws IOException {
        String v16 = loadMigrations().get("V1_6__payment_transactions.sql");
        assertNotNull(v16);

        List<String> expectedTokens = List.of(
                "CREATE TABLE IF NOT EXISTS payment_transactions",
                "CREATE TABLE IF NOT EXISTS payment_status_history",
                "chk_payment_tx_amount_positive",
                "chk_payment_tx_status_valid",
                "chk_payment_tx_currency_valid",
                "uq_payment_tx_active_pending_order",
                "uq_payment_tx_provider_tx_id",
                "idx_payment_tx_pending_expiry",
                "ALTER TABLE payment_transactions ENABLE ROW LEVEL SECURITY",
                "ALTER TABLE payment_status_history ENABLE ROW LEVEL SECURITY"
        );
        for (String token : expectedTokens) {
            assertTrue(v16.contains(token), "V1_6 missing expected token: " + token);
        }
    }
```

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=FlywayMigrationVerificationTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (compilation error: `PaymentTransaction` / `PaymentStatusHistory` missing, and `V1_6__payment_transactions.sql` missing).

**Step 3: Create `V1_6__payment_transactions.sql`**

```sql
-- Auditable payment transaction ledger and replay protection for Bakong KHQR payments.

CREATE TABLE IF NOT EXISTS payment_transactions (
    id                         UUID          PRIMARY KEY DEFAULT uuid_generate_v4(),
    order_id                   UUID          NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
    provider                   VARCHAR(30)   NOT NULL DEFAULT 'BAKONG_KHQR',
    status                     VARCHAR(20)   NOT NULL DEFAULT 'PENDING',
    amount                     NUMERIC(10,2) NOT NULL,
    currency                   VARCHAR(3)    NOT NULL,
    exchange_rate              NUMERIC(8,2)  NOT NULL,
    merchant_account_id        VARCHAR(100)  NOT NULL,
    bill_number                VARCHAR(32)   NOT NULL,
    khqr_payload               TEXT          NOT NULL,
    khqr_md5                   VARCHAR(32)   NOT NULL UNIQUE,
    khqr_deep_link             TEXT,
    provider_transaction_id    VARCHAR(128),
    expires_at                 TIMESTAMPTZ   NOT NULL,
    verified_at                TIMESTAMPTZ,
    failed_at                  TIMESTAMPTZ,
    failure_reason             VARCHAR(255),
    redacted_provider_metadata TEXT,
    created_at                 TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at                 TIMESTAMPTZ   NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_payment_tx_amount_positive   CHECK (amount > 0),
    CONSTRAINT chk_payment_tx_exchange_positive CHECK (exchange_rate > 0),
    CONSTRAINT chk_payment_tx_status_valid      CHECK (status IN ('PENDING', 'PAID', 'FAILED', 'EXPIRED')),
    CONSTRAINT chk_payment_tx_currency_valid    CHECK (currency IN ('USD', 'KHR'))
);

CREATE INDEX IF NOT EXISTS idx_payment_tx_order
    ON payment_transactions(order_id, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_tx_active_pending_order
    ON payment_transactions(order_id) WHERE status = 'PENDING';

CREATE UNIQUE INDEX IF NOT EXISTS uq_payment_tx_provider_tx_id
    ON payment_transactions(provider_transaction_id) WHERE provider_transaction_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_payment_tx_pending_expiry
    ON payment_transactions(expires_at) WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS payment_status_history (
    id          UUID        PRIMARY KEY DEFAULT uuid_generate_v4(),
    payment_id  UUID        NOT NULL REFERENCES payment_transactions(id) ON DELETE CASCADE,
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    source      VARCHAR(40) NOT NULL,
    note        TEXT,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_payment_status_history_payment
    ON payment_status_history(payment_id, changed_at DESC);

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_transactions FROM anon;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_status_history FROM anon;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_transactions FROM authenticated;
        REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON TABLE payment_status_history FROM authenticated;
    END IF;
END $$;

ALTER TABLE payment_transactions ENABLE ROW LEVEL SECURITY;
ALTER TABLE payment_status_history ENABLE ROW LEVEL SECURITY;
```

**Step 4: Create `PaymentStatus`, `PaymentTransaction`, `PaymentStatusHistory`, and repositories**

`PaymentStatus.java`:
```java
package com.ma.backend.modules.payment.enums;

public enum PaymentStatus {
    PENDING,
    PAID,
    FAILED,
    EXPIRED
}
```

`PaymentTransaction.java`:
```java
package com.ma.backend.modules.payment.entity;

import com.ma.backend.modules.order.entity.Order;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_transactions")
@Getter
@Setter
@NoArgsConstructor
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(nullable = false, length = 30)
    private String provider = "BAKONG_KHQR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status = PaymentStatus.PENDING;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "exchange_rate", nullable = false, precision = 8, scale = 2)
    private BigDecimal exchangeRate;

    @Column(name = "merchant_account_id", nullable = false, length = 100)
    private String merchantAccountId;

    @Column(name = "bill_number", nullable = false, length = 32)
    private String billNumber;

    @Column(name = "khqr_payload", nullable = false, columnDefinition = "TEXT")
    private String khqrPayload;

    @Column(name = "khqr_md5", nullable = false, unique = true, length = 32)
    private String khqrMd5;

    @Column(name = "khqr_deep_link", columnDefinition = "TEXT")
    private String khqrDeepLink;

    @Column(name = "provider_transaction_id", length = 128)
    private String providerTransactionId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "failed_at")
    private Instant failedAt;

    @Column(name = "failure_reason", length = 255)
    private String failureReason;

    @Column(name = "redacted_provider_metadata", columnDefinition = "TEXT")
    private String redactedProviderMetadata;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
```

`PaymentStatusHistory.java`:
```java
package com.ma.backend.modules.payment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_status_history")
@Getter
@Setter
@NoArgsConstructor
public class PaymentStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payment_id", nullable = false)
    private PaymentTransaction payment;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", nullable = false, length = 20)
    private String toStatus;

    @Column(nullable = false, length = 40)
    private String source;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @PrePersist
    protected void onCreate() {
        if (changedAt == null) {
            changedAt = Instant.now();
        }
    }
}
```

`PaymentTransactionRepository.java`:
```java
package com.ma.backend.modules.payment.repository;

import com.ma.backend.modules.payment.entity.PaymentTransaction;
import com.ma.backend.modules.payment.enums.PaymentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {

    Optional<PaymentTransaction> findFirstByOrderIdOrderByCreatedAtDesc(UUID orderId);

    Optional<PaymentTransaction> findByOrderIdAndStatus(UUID orderId, PaymentStatus status);

    Optional<PaymentTransaction> findByProviderTransactionId(String providerTransactionId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PaymentTransaction p WHERE p.order.id = :orderId ORDER BY p.createdAt DESC")
    List<PaymentTransaction> findByOrderIdForUpdate(@Param("orderId") UUID orderId);
}
```

`PaymentStatusHistoryRepository.java`:
```java
package com.ma.backend.modules.payment.repository;

import com.ma.backend.modules.payment.entity.PaymentStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PaymentStatusHistoryRepository extends JpaRepository<PaymentStatusHistory, UUID> {

    List<PaymentStatusHistory> findByPaymentIdOrderByChangedAtDesc(UUID paymentId);
}
```

Update `backend/scripts/verify-schema.sql`:
- Add `'payment_transactions'`, `'payment_status_history'` to `expected_table`.
- Add `'uq_payment_tx_active_pending_order'`, `'uq_payment_tx_provider_tx_id'`, `'idx_payment_tx_pending_expiry'` to `expected_index`.
- Add `'chk_payment_tx_amount_positive'`, `'chk_payment_tx_status_valid'`, `'chk_payment_tx_currency_valid'` to `expected_constraint`.

**Step 5: Run test to verify it passes**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=FlywayMigrationVerificationTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`.

**Step 6: Commit**

```powershell
git add backend/src/main/resources/db/migration/V1_6__payment_transactions.sql backend/src/main/java/com/ma/backend/modules/payment/ backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java backend/scripts/verify-schema.sql
git commit -m "feat(payment): add payment_transactions schema, entities, and repositories (#20)"
```

---

### Task 2: Externalized Bakong Configuration, `RestClient`, and Provider Exception Mapping

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/config/BakongProperties.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/config/PaymentConfig.java`
- Create: `backend/src/main/java/com/ma/backend/common/exception/PaymentProviderException.java`
- Modify: `backend/src/main/java/com/ma/backend/common/exception/GlobalExceptionHandler.java`
- Modify: `backend/src/main/resources/application.properties`
- Modify: `backend/src/main/resources/application-supabase.properties`
- Modify: `backend/src/test/resources/application-test.properties`
- Modify: `.env.example`
- Modify: `backend/src/test/java/com/ma/backend/config/ProfileConfigurationTest.java`

**Step 1: Add failing configuration tests in `ProfileConfigurationTest.java`**

Add a test asserting that `application.properties` externalizes `bakong.api.base-url`, `bakong.api.token`, `bakong.khqr.merchant-account-id`, `bakong.khqr.expiry-minutes` with `${BAKONG_...}` placeholders and no real secrets committed:
```java
    @Test
    void bakongConfigurationIsExternalizedWithoutHardcodedSecrets() throws IOException {
        ClassPathResource resource = new ClassPathResource("application.properties");
        Properties props = new Properties();
        try (var in = resource.getInputStream()) {
            props.load(in);
        }
        assertEquals("${BAKONG_API_BASE_URL:https://api-bakong.nbc.gov.kh}", props.getProperty("bakong.api.base-url"));
        assertEquals("${BAKONG_API_TOKEN:}", props.getProperty("bakong.api.token"));
        assertEquals("${BAKONG_MERCHANT_ACCOUNT_ID:ma_atelier@bkrt}", props.getProperty("bakong.khqr.merchant-account-id"));
        assertEquals("${BAKONG_KHQR_EXPIRY_MINUTES:15}", props.getProperty("bakong.khqr.expiry-minutes"));
    }
```

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=ProfileConfigurationTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (`expected: <${BAKONG_API_BASE_URL:...}> but was: <null>`).

**Step 3: Implement `BakongProperties`, `PaymentConfig`, `PaymentProviderException`, handler, and property entries**

`BakongProperties.java`:
```java
package com.ma.backend.modules.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "bakong")
public class BakongProperties {

    private Api api = new Api();
    private Khqr khqr = new Khqr();

    @Getter
    @Setter
    public static class Api {
        private String baseUrl = "https://api-bakong.nbc.gov.kh";
        private String token = "";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 10000;
    }

    @Getter
    @Setter
    public static class Khqr {
        private String merchantAccountId = "ma_atelier@bkrt";
        private String accountType = "INDIVIDUAL";
        private String merchantName = "MA Atelier";
        private String merchantCity = "Phnom Penh";
        private String merchantId = "";
        private String acquiringBank = "";
        private int expiryMinutes = 15;
        private String deepLinkBaseUrl = "";

        public Duration expiryDuration() {
            return Duration.ofMinutes(expiryMinutes > 0 ? expiryMinutes : 15);
        }
    }
}
```

`PaymentConfig.java`:
```java
package com.ma.backend.modules.payment.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(BakongProperties.class)
public class PaymentConfig {

    @Bean
    public RestClient bakongRestClient(BakongProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(properties.getApi().getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(properties.getApi().getReadTimeoutMs()));
        return RestClient.builder()
                .baseUrl(properties.getApi().getBaseUrl())
                .requestFactory(factory)
                .build();
    }
}
```

`PaymentProviderException.java`:
```java
package com.ma.backend.common.exception;

public class PaymentProviderException extends RuntimeException {

    public PaymentProviderException(String message, Throwable cause) {
        super(message, cause);
    }

    public PaymentProviderException(String message) {
        super(message);
    }
}
```

In `GlobalExceptionHandler.java`, add handler right after `handleStorageException`:
```java
    @ExceptionHandler(PaymentProviderException.class)
    public ResponseEntity<ErrorResponse> handlePaymentProviderException(
            PaymentProviderException ex,
            HttpServletRequest request
    ) {
        log.warn("Payment provider error on {}: {}", request.getRequestURI(), ex.getMessage());

        ErrorResponse error = ApiResponseUtil.error(
                HttpStatus.SERVICE_UNAVAILABLE,
                "PAYMENT_PROVIDER_ERROR",
                "Payment provider verification is temporarily unavailable.",
                request.getRequestURI()
        );

        return ResponseEntity
                .status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(error);
    }
```

Append to `backend/src/main/resources/application.properties`:
```properties

# Bakong KHQR Open API (externalized; token required for live verification)
bakong.api.base-url=${BAKONG_API_BASE_URL:https://api-bakong.nbc.gov.kh}
bakong.api.token=${BAKONG_API_TOKEN:}
bakong.api.connect-timeout-ms=${BAKONG_CONNECT_TIMEOUT_MS:5000}
bakong.api.read-timeout-ms=${BAKONG_READ_TIMEOUT_MS:10000}
bakong.khqr.merchant-account-id=${BAKONG_MERCHANT_ACCOUNT_ID:ma_atelier@bkrt}
bakong.khqr.account-type=${BAKONG_ACCOUNT_TYPE:INDIVIDUAL}
bakong.khqr.merchant-name=${BAKONG_MERCHANT_NAME:MA Atelier}
bakong.khqr.merchant-city=${BAKONG_MERCHANT_CITY:Phnom Penh}
bakong.khqr.merchant-id=${BAKONG_MERCHANT_ID:}
bakong.khqr.acquiring-bank=${BAKONG_ACQUIRING_BANK:}
bakong.khqr.expiry-minutes=${BAKONG_KHQR_EXPIRY_MINUTES:15}
bakong.khqr.deep-link-base-url=${BAKONG_DEEP_LINK_BASE_URL:}
```

Append matching externalized Bakong entries to `application-supabase.properties`, `application-test.properties` (with `bakong.api.base-url=http://localhost:9998`, `bakong.api.token=test-bakong-token`), and `.env.example` (documented placeholders only).

**Step 4: Run tests to verify they pass**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest="ProfileConfigurationTest,BackendApplicationTests"; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS (all tests green, application context boots cleanly).

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/config/ backend/src/main/java/com/ma/backend/common/exception/ backend/src/main/resources/application.properties backend/src/main/resources/application-supabase.properties backend/src/test/resources/application-test.properties .env.example backend/src/test/java/com/ma/backend/config/ProfileConfigurationTest.java
git commit -m "feat(payment): externalize Bakong KHQR properties and provider client config (#20)"
```

---

### Task 3: Deterministic EMVCo KHQR Payload Generator (`KhqrPayloadGenerator`)

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/khqr/KhqrGenerationRequest.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/khqr/GeneratedKhqr.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/khqr/KhqrPayloadGenerator.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/khqr/EmvKhqrPayloadGenerator.java`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/khqr/EmvKhqrPayloadGeneratorTest.java`

**Step 1: Write failing unit tests in `EmvKhqrPayloadGeneratorTest.java`**

Test cases:
1. Generates valid dynamic EMVCo KHQR for `USD` (Tag `00=01`, Tag `01=12`, Tag `29` for `INDIVIDUAL`, Tag `53=840`, Tag `54` amount, Tag `58=KH`, Tag `62` bill number, Tag `99` timestamps, Tag `63` 4-hex uppercase CRC-16/CCITT-FALSE matching recalculated CRC, and 32-char lowercase hex MD5 of full QR payload).
2. Generates valid dynamic KHQR for `KHR` (Tag `53=116`, integer amount with no decimals) and `MERCHANT` account type (Tag `30` with subtags `00`, `01`, `02`).
3. Rejects invalid currency, non-positive amount, blank merchant account ID, or non-future expiry with `BadRequestException`.

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=EmvKhqrPayloadGeneratorTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (classes not defined).

**Step 3: Implement KHQR generator records, interface, and `EmvKhqrPayloadGenerator`**

`KhqrGenerationRequest.java`:
```java
package com.ma.backend.modules.payment.khqr;

import java.math.BigDecimal;
import java.time.Instant;

public record KhqrGenerationRequest(
        String merchantAccountId,
        String accountType,
        String merchantId,
        String acquiringBank,
        String merchantName,
        String merchantCity,
        String billNumber,
        BigDecimal amount,
        String currency,
        Instant createdAt,
        Instant expiresAt,
        String deepLinkBaseUrl
) {}
```

`GeneratedKhqr.java`:
```java
package com.ma.backend.modules.payment.khqr;

public record GeneratedKhqr(
        String qrPayload,
        String md5,
        String deepLink
) {}
```

`KhqrPayloadGenerator.java`:
```java
package com.ma.backend.modules.payment.khqr;

public interface KhqrPayloadGenerator {

    GeneratedKhqr generateDynamicKhqr(KhqrGenerationRequest request);
}
```

`EmvKhqrPayloadGenerator.java`:
```java
package com.ma.backend.modules.payment.khqr;

import com.ma.backend.common.exception.BadRequestException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

@Component
public class EmvKhqrPayloadGenerator implements KhqrPayloadGenerator {

    private static final String CURRENCY_USD = "840";
    private static final String CURRENCY_KHR = "116";

    @Override
    public GeneratedKhqr generateDynamicKhqr(KhqrGenerationRequest request) {
        validate(request);

        String currencyCode = resolveCurrencyCode(request.currency());
        String formattedAmount = formatAmount(request.amount(), request.currency());
        String accountTag = buildMerchantAccountTag(request);
        String merchantName = truncate(request.merchantName().trim(), 25);
        String merchantCity = truncate(request.merchantCity().trim(), 15);
        String billNumber = truncate(request.billNumber().trim(), 25);

        String additionalData = tlv("01", billNumber);
        String timestampData = tlv("00", String.valueOf(request.createdAt().toEpochMilli()))
                + tlv("01", String.valueOf(request.expiresAt().toEpochMilli()));

        String bodyWithoutCrc = tlv("00", "01")
                + tlv("01", "12")
                + accountTag
                + tlv("52", "5999")
                + tlv("53", currencyCode)
                + tlv("54", formattedAmount)
                + tlv("58", "KH")
                + tlv("59", merchantName)
                + tlv("60", merchantCity)
                + tlv("62", additionalData)
                + tlv("99", timestampData)
                + "6304";

        String crc = computeCrc16Ccitt(bodyWithoutCrc);
        String qrPayload = bodyWithoutCrc + crc;
        String md5 = computeMd5Hex(qrPayload);
        String deepLink = buildDeepLink(request.deepLinkBaseUrl(), qrPayload);

        return new GeneratedKhqr(qrPayload, md5, deepLink);
    }

    static String computeCrc16Ccitt(String input) {
        // EMVCo CRC-16/CCITT-FALSE: polynomial 0x1021, initial value 0xFFFF.
        int crc = 0xFFFF;
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        for (byte b : bytes) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return String.format(Locale.ROOT, "%04X", crc & 0xFFFF);
    }

    private void validate(KhqrGenerationRequest request) {
        if (request == null) {
            throw new BadRequestException("KHQR generation request is required.");
        }
        if (!StringUtils.hasText(request.merchantAccountId())) {
            throw new BadRequestException("Merchant Bakong account ID is required.");
        }
        if (!StringUtils.hasText(request.merchantName()) || !StringUtils.hasText(request.merchantCity())) {
            throw new BadRequestException("Merchant name and city are required.");
        }
        if (!StringUtils.hasText(request.billNumber())) {
            throw new BadRequestException("Order bill number is required.");
        }
        if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("Payment amount must be positive.");
        }
        if (request.createdAt() == null || request.expiresAt() == null
                || !request.expiresAt().isAfter(request.createdAt())) {
            throw new BadRequestException("KHQR expiry timestamp must be after creation timestamp.");
        }
    }

    private String resolveCurrencyCode(String currency) {
        if ("USD".equalsIgnoreCase(currency)) {
            return CURRENCY_USD;
        }
        if ("KHR".equalsIgnoreCase(currency)) {
            return CURRENCY_KHR;
        }
        throw new BadRequestException("Unsupported KHQR currency: " + currency);
    }

    private String formatAmount(BigDecimal amount, String currency) {
        if ("KHR".equalsIgnoreCase(currency)) {
            return amount.setScale(0, RoundingMode.HALF_UP).toPlainString();
        }
        return amount.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private String buildMerchantAccountTag(KhqrGenerationRequest request) {
        StringBuilder inner = new StringBuilder();
        inner.append(tlv("00", truncate(request.merchantAccountId().trim(), 32)));
        if ("MERCHANT".equalsIgnoreCase(request.accountType())) {
            if (StringUtils.hasText(request.merchantId())) {
                inner.append(tlv("01", truncate(request.merchantId().trim(), 32)));
            }
            if (StringUtils.hasText(request.acquiringBank())) {
                inner.append(tlv("02", truncate(request.acquiringBank().trim(), 32)));
            }
            return tlv("30", inner.toString());
        }
        return tlv("29", inner.toString());
    }

    private String tlv(String tag, String value) {
        int byteLen = value.getBytes(StandardCharsets.UTF_8).length;
        if (byteLen > 99) {
            throw new BadRequestException("KHQR TLV field " + tag + " exceeds 99 bytes.");
        }
        return tag + String.format(Locale.ROOT, "%02d", byteLen) + value;
    }

    private String truncate(String value, int maxLen) {
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    private String computeMd5Hex(String payload) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            return HexFormat.of().formatHex(md5.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("MD5 algorithm unavailable.", ex);
        }
    }

    private String buildDeepLink(String baseUrl, String qrPayload) {
        if (!StringUtils.hasText(baseUrl)) {
            return null;
        }
        String separator = baseUrl.contains("?") ? "&" : "?";
        return baseUrl.trim() + separator + "qr=" + URLEncoder.encode(qrPayload, StandardCharsets.UTF_8);
    }
}
```

**Step 4: Run test to verify it passes**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=EmvKhqrPayloadGeneratorTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/khqr/ backend/src/test/java/com/ma/backend/modules/payment/khqr/
git commit -m "feat(payment): add EMVCo KHQR payload, CRC16, and MD5 generator (#20)"
```

---

### Task 4: Authoritative Bakong Open API Client & Metadata Redactor

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/client/BakongApiClient.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/client/BakongTransactionCheckResult.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/client/HttpBakongApiClient.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/client/PaymentMetadataRedactor.java`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/client/HttpBakongApiClientTest.java`

**Step 1: Write failing tests in `HttpBakongApiClientTest.java`**

Use `RestClient.Builder` + `MockRestServiceServer.bindTo(builder).build()` to verify:
1. `POST /v1/check_transaction_by_md5` sends `Authorization: Bearer <token>` and `{"md5":"..."}` and maps `responseCode=0` with `data` (`hash`, `fromAccountId`, `toAccountId`, `currency`, `amount`, `externalRef`, `createdDateMs`, `acknowledgedDateMs`) to `Outcome.PAID`.
2. `responseCode=1` ("Transaction could not be found") maps cleanly to `Outcome.NOT_FOUND`.
3. `responseCode=3` ("Transaction failed") maps cleanly to `Outcome.FAILED`.
4. `responseCode=6` / HTTP 401 / HTTP 500 / malformed JSON / network timeout / blank configured token throws `PaymentProviderException` **without** embedding the raw bearer token in the exception message.
5. `PaymentMetadataRedactor.redact(...)` masks `fromAccountId` (e.g., `dara.sok@aclb` -> `da***@aclb`) and never includes any authorization token or raw headers.

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=HttpBakongApiClientTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (classes not defined).

**Step 3: Implement `BakongApiClient`, `BakongTransactionCheckResult`, `HttpBakongApiClient`, and `PaymentMetadataRedactor`**

`BakongTransactionCheckResult.java`:
```java
package com.ma.backend.modules.payment.client;

import java.math.BigDecimal;

public record BakongTransactionCheckResult(
        Outcome outcome,
        Integer responseCode,
        String responseMessage,
        String transactionHash,
        String fromAccountId,
        String toAccountId,
        String currency,
        BigDecimal amount,
        String externalRef,
        Long createdDateMs,
        Long acknowledgedDateMs
) {
    public enum Outcome {
        PAID,
        NOT_FOUND,
        FAILED
    }
}
```

`BakongApiClient.java`:
```java
package com.ma.backend.modules.payment.client;

public interface BakongApiClient {

    BakongTransactionCheckResult checkTransactionByMd5(String md5);
}
```

`HttpBakongApiClient.java` (uses `RestClient` + `tools.jackson.databind.JsonNode` / `ObjectMapper`):
- Validates `StringUtils.hasText(properties.getApi().getToken())` before calling; if missing, throws `PaymentProviderException("Bakong API token is not configured.")`.
- Calls `POST /v1/check_transaction_by_md5` with `Authorization: Bearer <token>` and `Map.of("md5", md5)`.
- Parses response JSON safely with `tools.jackson.databind.ObjectMapper`:
  - Reads `responseCode` (supports both top-level `responseCode` and nested `status.code` documented across Bakong Open API versions).
  - `0`: requires non-null `data` node and parses `hash`, `fromAccountId`, `toAccountId`, `currency`, `amount` (via `new BigDecimal(node.asText())` — rejects malformed non-numeric amount with `PaymentProviderException`), `externalRef`, `createdDateMs`, `acknowledgedDateMs`. If `data` is missing or malformed, throws `PaymentProviderException("Malformed Bakong response payload.")`.
  - `1`: returns `Outcome.NOT_FOUND`.
  - `3`: returns `Outcome.FAILED`.
  - `6` or any other code: throws `PaymentProviderException("Bakong verification rejected with code " + code)`.
- Wraps `RestClientResponseException`, `RestClientException`, and Jackson parse exceptions into `PaymentProviderException` without logging or exposing `properties.getApi().getToken()`.

`PaymentMetadataRedactor.java` (uses `tools.jackson.databind.ObjectMapper`):
```java
package com.ma.backend.modules.payment.client;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class PaymentMetadataRedactor {

    private final ObjectMapper objectMapper;

    public String toRedactedJson(BakongTransactionCheckResult result) {
        if (result == null) {
            return null;
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        safe.put("outcome", result.outcome() != null ? result.outcome().name() : null);
        safe.put("responseCode", result.responseCode());
        safe.put("responseMessage", result.responseMessage());
        safe.put("transactionHash", result.transactionHash());
        safe.put("fromAccountId", maskAccountId(result.fromAccountId()));
        safe.put("toAccountId", result.toAccountId());
        safe.put("currency", result.currency());
        safe.put("amount", result.amount() != null ? result.amount().toPlainString() : null);
        safe.put("externalRef", result.externalRef());
        safe.put("createdDateMs", result.createdDateMs());
        safe.put("acknowledgedDateMs", result.acknowledgedDateMs());
        return objectMapper.writeValueAsString(safe);
    }

    public String maskAccountId(String accountId) {
        if (!StringUtils.hasText(accountId)) {
            return null;
        }
        String trimmed = accountId.trim();
        int atIndex = trimmed.indexOf('@');
        if (atIndex <= 0) {
            return trimmed.length() <= 2 ? "***" : trimmed.substring(0, 2) + "***";
        }
        String local = trimmed.substring(0, atIndex);
        String domain = trimmed.substring(atIndex);
        String prefix = local.length() <= 2 ? "" : local.substring(0, 2);
        return prefix + "***" + domain;
    }
}
```

**Step 4: Run test to verify it passes**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=HttpBakongApiClientTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/client/ backend/src/test/java/com/ma/backend/modules/payment/client/
git commit -m "feat(payment): implement Bakong Open API MD5 verification client and redactor (#20)"
```

---

### Task 5: Bakong Payment Orchestration Service (`BakongPaymentServiceImpl`)

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/dto/request/InitiateKhqrPaymentRequest.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/dto/response/KhqrPaymentResponse.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/dto/response/PaymentStatusHistoryResponse.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/dto/response/AdminPaymentDetailResponse.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/service/BakongPaymentService.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/service/impl/BakongPaymentServiceImpl.java`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/service/impl/BakongPaymentServiceImplTest.java`

**Step 1: Write failing unit tests in `BakongPaymentServiceImplTest.java`**

Cover every `ECOM-009` acceptance criterion:
1. `initiateKhqrPayment` creates a new `PENDING` payment for an owned, unexpired `PAYMENT_PENDING` `BAKONG_KHQR` order, persists `payment_transactions` + `payment_status_history(null -> PENDING, INITIATE)`, and syncs `order.khqrString`, `order.khqrMd5`, `order.khqrDeepLink`, `order.khqrExpiresAt`.
2. `initiateKhqrPayment` returns the existing unexpired `PENDING` payment idempotently when called twice for the same order (never generates a duplicate active QR).
3. `initiateKhqrPayment` rejects non-owned order (`404`), non-`PAYMENT_PENDING` order (`409`), already-expired order (`409`), unsupported currency mismatch (`400`), or inactive user (`401`).
4. `verifyOrGetCustomerPaymentStatus` confirms payment when `BakongApiClient` returns `PAID` with matching `amount`, `currency`, `toAccountId`, and unused `transactionHash`: transitions `PENDING -> PAID`, records redacted metadata & `payment_status_history`, calls `orderService.markOrderPaid(orderId, txHash, ...)`.
5. `verifyOrGetCustomerPaymentStatus` stays `PENDING` when Bakong returns `NOT_FOUND` (order remains `PAYMENT_PENDING`).
6. `verifyOrGetCustomerPaymentStatus` marks payment `FAILED` (without cancelling order prematurely or double-confirming) when Bakong returns `FAILED`, or rejects with `ConflictException` and records audit history on:
   - amount mismatch (e.g., paid `$50.00` vs order `$100.00`)
   - currency mismatch (`KHR` vs `USD`)
   - merchant account mismatch (`attacker@bkrt` vs `ma_atelier@bkrt`)
   - bill reference mismatch (when `externalRef` is present and != `order.orderNumber`)
   - replayed `providerTransactionId` already bound to a different order!
7. Duplicate verification / replay calls on an already-`PAID` payment return the existing `PAID` response idempotently without re-invoking `BakongApiClient` or `OrderService.markOrderPaid`.
8. Expired `PENDING` payment (`expiresAt < now`) transitions payment to `EXPIRED` and leaves order/payment state consistent (does not mark `PAID` without authoritative confirmation; delegates expiry cleanly if order is still pending).
9. Admin `reconcilePayment(orderId)` runs authoritative provider verification without ownership check and records `source = ADMIN_RECONCILE`.

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=BakongPaymentServiceImplTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (service/DTO classes not defined).

**Step 3: Implement DTOs, `BakongPaymentService`, and `BakongPaymentServiceImpl`**

Key invariants inside `BakongPaymentServiceImpl`:
- Always lock `Order` FIRST via `orderRepository.findByIdForUpdate(orderId)`, then lock `PaymentTransaction` via `paymentTransactionRepository.findByOrderIdForUpdate(orderId)` (consistent global lock order -> deadlock-free).
- On `initiateKhqrPayment(InitiateKhqrPaymentRequest request)`:
  - Load active user via `currentUserService.getUserId()`.
  - Verify `order.getCustomer().getId().equals(userId)` (throw `ResourceNotFoundException` otherwise).
  - Verify `order.getStatus() == OrderStatus.PAYMENT_PENDING` (throw `ConflictException` otherwise).
  - Verify `"BAKONG_KHQR".equalsIgnoreCase(order.getPaymentMethod())` (throw `BadRequestException` otherwise).
  - If `request.getCurrency()` is non-blank and does not match `order.getPaymentCurrency()`, throw `BadRequestException("Requested currency must match order payment currency.")`.
  - Check existing locked payments:
    - If a `PENDING` payment exists and `existing.getExpiresAt().isAfter(now)`, return it idempotently.
    - If a `PAID` payment exists, throw `ConflictException("Order payment is already confirmed.")`.
    - If `order.getKhqrExpiresAt() != null && !order.getKhqrExpiresAt().isAfter(now)`, throw `ConflictException("Order payment window has expired.")`.
  - Compute `expiresAt`: use `order.getKhqrExpiresAt()` if non-null and in the future (so payment QR expiry aligns tightly with the order's inventory reservation expiry!), otherwise `now.plus(bakongProperties.getKhqr().expiryDuration())`.
  - Generate KHQR via `khqrPayloadGenerator.generateDynamicKhqr(...)`.
  - Save `PaymentTransaction` (`status = PENDING`), record `PaymentStatusHistory(null -> PENDING, "INITIATE", ...)`, sync `order.khqrString` / `khqrMd5` / `khqrDeepLink` / `khqrExpiresAt`, save `order`, and return `KhqrPaymentResponse`.
- On `verifyPaymentInternal(UUID orderId, UUID expectedCustomerId, String source)`:
  - Lock `order` (`findByIdForUpdate`), verify ownership if `expectedCustomerId != null`.
  - Lock latest `PaymentTransaction` for `orderId` (`findByOrderIdForUpdate`, throw `ResourceNotFoundException("Payment not found for order.")` if none).
  - If `payment.getStatus() == PaymentStatus.PAID`, return `toResponse(payment, order)` immediately (idempotent!).
  - If `payment.getStatus() == PaymentStatus.FAILED || payment.getStatus() == PaymentStatus.EXPIRED`, return `toResponse(payment, order)` (or on `ADMIN_RECONCILE`, allow re-checking only if order is still `PAYMENT_PENDING`).
  - If `order.getStatus() != OrderStatus.PAYMENT_PENDING`:
    - If `order.getStatus() == OrderStatus.CANCELLED`: mark `PENDING` payment `EXPIRED` if overdue else `FAILED` with note `"Order was already cancelled"`, record history, save, and return.
    - Throw `ConflictException("Order is not awaiting payment.")`.
  - If `!payment.getExpiresAt().isAfter(now)` and `source` is not `ADMIN_RECONCILE`:
    - Transition payment `PENDING -> EXPIRED` (`failedAt = now`, `failureReason = "KHQR payment expired"`), record `PaymentStatusHistory`, save, and return `toResponse(payment, order)` (leaving expiry/restock consistently coordinated with `OrderService.expireUnpaidOrder`).
  - Call `BakongTransactionCheckResult result = bakongApiClient.checkTransactionByMd5(payment.getKhqrMd5())`.
  - Handle `result.outcome()`:
    - `NOT_FOUND`: return current `PENDING` response (no status mutation).
    - `FAILED`: transition `PENDING -> FAILED`, store `metadataRedactor.toRedactedJson(result)`, record history, save, return.
    - `PAID`: run ALL authoritative checks before mutating to `PAID`:
      1. `StringUtils.hasText(result.transactionHash())`
      2. Replay check: `paymentTransactionRepository.findByProviderTransactionId(txHash)` must be empty or match this exact `payment.getId()`.
      3. Merchant check: `payment.getMerchantAccountId().equalsIgnoreCase(trimmed(result.toAccountId()))`.
      4. Currency check: `payment.getCurrency().equalsIgnoreCase(trimmed(result.currency()))`.
      5. Amount check: `result.amount() != null && result.amount().compareTo(payment.getAmount()) == 0`.
      6. Reference check: if `StringUtils.hasText(result.externalRef())`, must equal `payment.getBillNumber()`.
      - If ANY check fails: persist redacted metadata + audit note (`PENDING -> FAILED` or security mismatch audit row), save, and throw `ConflictException("Bakong transaction verification failed: " + mismatchReason)`.
      - If ALL checks pass: set `status = PAID`, `providerTransactionId = txHash`, `verifiedAt = now`, `redactedProviderMetadata = metadataRedactor.toRedactedJson(result)`, save `payment`, insert `PaymentStatusHistory(PENDING -> PAID, source, "Verified via Bakong check_transaction_by_md5")`, call `orderService.markOrderPaid(order.getId(), txHash, "Bakong KHQR verified (" + source + ")")`, and return `toResponse(payment, order)`.

**Step 4: Run test to verify it passes**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=BakongPaymentServiceImplTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/dto/ backend/src/main/java/com/ma/backend/modules/payment/service/ backend/src/test/java/com/ma/backend/modules/payment/service/
git commit -m "feat(payment): implement Bakong KHQR initiation and authoritative verification service (#20)"
```

---

### Task 6: Payment REST Controllers, Security Tests, API Contract Docs, and PR #1

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/controller/PaymentController.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/controller/AdminPaymentController.java`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/controller/PaymentControllerTest.java`
- Create: `docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md`
- Modify: `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`
- Modify: `backend/src/test/java/com/ma/backend/docs/ApiContractDocumentationTest.java`
- Modify: `ReadMe.md`

**Step 1: Write failing controller & contract tests**

In `PaymentControllerTest.java` (standalone `MockMvcBuilders` + `GlobalExceptionHandler`, matching `OrderControllerTest`):
- Verify `AdminPaymentController` carries `@PreAuthorize("hasRole('ADMIN')")`.
- `POST /api/v1/payments/khqr/initiate` returns `201 Created` with `SuccessResponse<KhqrPaymentResponse>`.
- `GET /api/v1/payments/khqr/status/{orderId}` returns `200 OK`.
- `POST /api/v1/payments/khqr/verify/{orderId}` accepts no payment-proof request body (even if a client posts `{"status":"PAID","amount":0.01,"transactionId":"fake"}`, controller ignores body and delegates only `orderId` to `bakongPaymentService.verifyCustomerPayment(orderId)` — untrusted client input can never mark paid!).
- `GET /api/v1/admin/payments/{orderId}` and `POST /api/v1/admin/payments/{orderId}/reconcile` return `200 OK`, and `PaymentProviderException` maps to `503 SERVICE_UNAVAILABLE` with error code `PAYMENT_PROVIDER_ERROR`.

In `ApiContractDocumentationTest.java`:
- Add `PaymentController.class` and `AdminPaymentController.class` to `CONTROLLERS`.

**Step 2: Run tests to verify they fail**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest="PaymentControllerTest,ApiContractDocumentationTest"; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL (controllers missing and docs not yet updated).

**Step 3: Implement `PaymentController` and `AdminPaymentController`**

`PaymentController.java`:
- `@RestController`, `@RequestMapping("/api/v1/payments/khqr")`, `@RequiredArgsConstructor`
- `@PostMapping("/initiate")` -> `201 Created` (`ApiResponseUtil.success(HttpStatus.CREATED, "KHQR payment initiated successfully", bakongPaymentService.initiateKhqrPayment(request))`)
- `@GetMapping("/status/{orderId}")` -> `200 OK` (`ApiResponseUtil.success("Payment status retrieved successfully", bakongPaymentService.getCustomerPaymentStatus(orderId))`)
- `@PostMapping("/verify/{orderId}")` -> `200 OK` (`ApiResponseUtil.success("Payment verification completed", bakongPaymentService.verifyCustomerPayment(orderId))`)

`AdminPaymentController.java`:
- `@RestController`, `@RequestMapping("/api/v1/admin/payments")`, `@RequiredArgsConstructor`, `@PreAuthorize("hasRole('ADMIN')")`
- `@GetMapping("/{orderId}")` -> `200 OK` (`ApiResponseUtil.success("Payment details retrieved successfully", bakongPaymentService.getAdminPaymentDetail(orderId))`)
- `@PostMapping("/{orderId}/reconcile")` -> `200 OK` (`ApiResponseUtil.success("Payment reconciled successfully", bakongPaymentService.reconcileAdminPayment(orderId))`)

**Step 4: Update `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`, create `docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md`, and link from `ReadMe.md`**

- Add **Section 2.12 Bakong KHQR Payments (`PaymentController`)** and **Section 2.13 Admin Payments (`AdminPaymentController`)** with exact implemented routes, and remove Bakong KHQR from Section 3 (Planned Endpoints), noting explicitly why NBC Bakong Open API uses authoritative `check_transaction_by_md5` pull verification instead of an unverified webhook.
- Document state machine (`PENDING -> PAID | FAILED | EXPIRED`), EMVCo TLV fields, redaction guarantees, replay protection, and externalized `BAKONG_*` env vars in `docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md`.

**Step 5: Run full Maven test suite**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: `BUILD SUCCESS`, 0 failures, 0 errors, 0 skipped (100+ tests passing).

**Step 6: Commit, push, and open PR for Issue `#20` targeting `development`**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/controller/ backend/src/test/java/com/ma/backend/modules/payment/controller/ backend/src/test/java/com/ma/backend/docs/ApiContractDocumentationTest.java docs/API_CONTRACT_AND_DATABASE_SCHEMA.md docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md ReadMe.md
git commit -m "feat(payment): expose Bakong KHQR endpoints and align API docs (#20)"
git push -u origin feat/ecom-009-bakong-khqr-payment
```
Open PR targeting `development` (`gh pr create --base development --head feat/ecom-009-bakong-khqr-payment ...`) linking `Closes #20`. Wait for user review & merge into `development` before starting Phase B.

---

## Phase B — Issue `#21` (`ECOM-010`): Payment Expiry and Inventory Release Worker

**Feature branch:** `feat/ecom-010-payment-expiry-worker` (cut from latest `origin/development` AFTER Phase A PR merges)

```powershell
git fetch origin; if ($LASTEXITCODE -ne 0) { exit 1 }
git checkout development; if ($LASTEXITCODE -ne 0) { exit 1 }
git pull --ff-only origin development; if ($LASTEXITCODE -ne 0) { exit 1 }
git checkout -b feat/ecom-010-payment-expiry-worker; if ($LASTEXITCODE -ne 0) { exit 1 }
```

---

### Task 7: Retire Legacy `fn_release_expired_khqr_orders()`, Add `expireByOrderId`, and Harden `OrderServiceImpl.expireUnpaidOrder`

**Files:**
- Create: `backend/src/main/resources/db/migration/V1_7__retire_legacy_khqr_expiry_function.sql`
- Modify: `backend/scripts/verify-schema.sql`
- Modify: `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/inventory/service/InventoryReservationService.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/inventory/service/impl/InventoryReservationServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/service/impl/OrderServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/order/service/impl/OrderServiceImplTest.java`

**Step 1: Add failing tests**

1. In `FlywayMigrationVerificationTest`: assert `V1_7__retire_legacy_khqr_expiry_function.sql` exists and contains `DROP FUNCTION IF EXISTS fn_release_expired_khqr_orders()`.
2. In `OrderServiceImplTest`: add test `expireUnpaidOrderRejectsPaidOrderAndDoesNotCancelOrReleaseStock()`:
   - Given a `PAID` order, calling `orderService.expireUnpaidOrder(orderId, "expired")` MUST throw `ConflictException("Only PAYMENT_PENDING orders can expire.")` and MUST NEVER call `orderRepository.save` or `inventoryReservationService.expireByOrderId` / `releaseByOrderId`.
3. In `OrderServiceImplTest`: verify `expireUnpaidOrder` on a `PAYMENT_PENDING` order calls `inventoryReservationService.expireByOrderId(orderId, reason)` (marking reservations `EXPIRED`, not `RELEASED`).

**Step 2: Run tests to verify they fail**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest="FlywayMigrationVerificationTest,OrderServiceImplTest"; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL.

**Step 3: Implement `V1_7`, `verify-schema.sql` update, `expireByOrderId`, and `OrderServiceImpl` guard**

`V1_7__retire_legacy_khqr_expiry_function.sql`:
```sql
-- Retire legacy V1_1 expiry function so Spring Boot PaymentExpiryWorker is the single authoritative expiry mechanism.
-- The legacy function bypassed inventory_reservations and payment_transactions.
DROP FUNCTION IF EXISTS fn_release_expired_khqr_orders();
```

In `backend/scripts/verify-schema.sql`:
- Remove `'fn_release_expired_khqr_orders'` from `expected_proc` (keep `'fn_sync_product_rating'` and `'fn_orders_updated_at'`).

In `InventoryReservationService.java`:
- Add `List<InventoryReservationSummary> expireByOrderId(UUID orderId, String reason);`

In `InventoryReservationServiceImpl.java`:
- Implement `expireByOrderId(UUID orderId, String reason)` reusing the same idempotent lock-and-restore logic as `releaseInternal`, parameterized by target terminal status (`ReservationStatus.RELEASED` vs `ReservationStatus.EXPIRED`):
  - If all reservations are already `EXPIRED` or `RELEASED`, return summaries without restoring stock a second time.
  - If any reservation is `CONSUMED`, throw `ConflictException("Consumed inventory reservation cannot be expired.")`.
  - Otherwise restore stock for `ACTIVE` reservations in deterministic UUID order (`TreeMap<>(Comparator.comparing(UUID::toString))`), set `status = ReservationStatus.EXPIRED`, `releasedAt = now`, `releaseReason = sanitizeReason(reason)`, save, and return.

In `OrderServiceImpl.java` (`expireUnpaidOrder`):
```java
    @Override
    @Transactional
    public OrderDetailResponse expireUnpaidOrder(UUID orderId, String note) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found."));

        OrderStatus previous = order.getStatus();
        if (previous != OrderStatus.PAYMENT_PENDING) {
            throw new ConflictException("Only PAYMENT_PENDING orders can expire.");
        }
        transitionPolicy.assertCanTransition(previous, OrderStatus.CANCELLED);

        String reason = StringUtils.hasText(note) ? note.trim() : "Payment expired; order cancelled";
        expireActiveReservationsIfPresent(order.getId(), reason);

        order.setStatus(OrderStatus.CANCELLED);
        Order saved = orderRepository.save(order);
        recordHistory(saved, previous, OrderStatus.CANCELLED, null, reason);
        return toDetailResponse(saved);
    }
```
Where `expireActiveReservationsIfPresent` checks `getReservationsByOrderId(orderId)` for any `ACTIVE` reservation and calls `inventoryReservationService.expireByOrderId(orderId, reason)`.

**Step 4: Run tests to verify they pass**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest="FlywayMigrationVerificationTest,OrderServiceImplTest,InventoryReservationConcurrencyTest"; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/resources/db/migration/V1_7__retire_legacy_khqr_expiry_function.sql backend/scripts/verify-schema.sql backend/src/main/java/com/ma/backend/modules/inventory/ backend/src/main/java/com/ma/backend/modules/order/ backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java backend/src/test/java/com/ma/backend/modules/order/service/impl/OrderServiceImplTest.java
git commit -m "feat(payment): retire legacy expiry SQL function and harden order/reservation expiry (#21)"
```

---

### Task 8: Configurable Expiry Properties, Scheduling Config, and Candidate Query

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/config/PaymentExpiryProperties.java`
- Create: `backend/src/main/java/com/ma/backend/config/SchedulingConfig.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/payment/config/PaymentConfig.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/repository/OrderRepository.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/service/impl/CheckoutServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/order/service/impl/CheckoutServiceImplTest.java`
- Modify: `backend/src/main/resources/application.properties`
- Modify: `backend/src/main/resources/application-supabase.properties`
- Modify: `backend/src/test/resources/application-test.properties`
- Modify: `.env.example`

**Step 1: Add failing test in `CheckoutServiceImplTest.java`**

Verify `placeOrder` uses the configured `PaymentExpiryProperties` TTL (e.g., `ttlMinutes = 20`) for both `order.khqrExpiresAt` and the `Duration` passed to `inventoryReservationService.reserveStock(...)`.

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=CheckoutServiceImplTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL.

**Step 3: Implement `PaymentExpiryProperties`, `SchedulingConfig`, `OrderRepository` candidate query, and `CheckoutServiceImpl` alignment**

`PaymentExpiryProperties.java`:
```java
package com.ma.backend.modules.payment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@Getter
@Setter
@ConfigurationProperties(prefix = "app.payment.expiry")
public class PaymentExpiryProperties {

    private boolean enabled = true;
    private int ttlMinutes = 15;
    private int graceSeconds = 30;
    private long pollIntervalMs = 60000L;
    private int batchSize = 50;
    private int maxRetries = 3;
    private long retryBackoffMs = 200L;

    public Duration ttlDuration() {
        return Duration.ofMinutes(ttlMinutes > 0 ? ttlMinutes : 15);
    }

    public Duration graceDuration() {
        return Duration.ofSeconds(Math.max(graceSeconds, 0));
    }
}
```

`SchedulingConfig.java` (gated so unit tests with `app.payment.expiry.enabled=false` never spin background schedulers):
```java
package com.ma.backend.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "app.payment.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class SchedulingConfig {
}
```

Register `PaymentExpiryProperties.class` in `@EnableConfigurationProperties({BakongProperties.class, PaymentExpiryProperties.class})` on `PaymentConfig`.

In `OrderRepository.java`, add:
```java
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
```

In `CheckoutServiceImpl.java`:
- Inject `PaymentExpiryProperties paymentExpiryProperties` and use `Duration ttl = paymentExpiryProperties.ttlDuration();` instead of hardcoded `InventoryReservationService.DEFAULT_RESERVATION_TTL` for both `expiresAt` and `inventoryReservationService.reserveStock(...)`.
- Update `CheckoutServiceImplTest` constructor setup accordingly.

Add to `application.properties` & `application-supabase.properties`:
```properties
# Payment expiry & inventory release worker
app.payment.expiry.enabled=${PAYMENT_EXPIRY_WORKER_ENABLED:true}
app.payment.expiry.ttl-minutes=${PAYMENT_EXPIRY_MINUTES:15}
app.payment.expiry.grace-seconds=${PAYMENT_EXPIRY_GRACE_SECONDS:30}
app.payment.expiry.poll-interval-ms=${PAYMENT_EXPIRY_POLL_INTERVAL_MS:60000}
app.payment.expiry.batch-size=${PAYMENT_EXPIRY_BATCH_SIZE:50}
app.payment.expiry.max-retries=${PAYMENT_EXPIRY_MAX_RETRIES:3}
app.payment.expiry.retry-backoff-ms=${PAYMENT_EXPIRY_RETRY_BACKOFF_MS:200}
```
In `application-test.properties`: set `app.payment.expiry.enabled=false` and `app.payment.expiry.grace-seconds=0`.
Document `PAYMENT_EXPIRY_*` variables in `.env.example`.

**Step 4: Run tests to verify they pass**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest="CheckoutServiceImplTest,BackendApplicationTests"; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/config/ backend/src/main/java/com/ma/backend/config/SchedulingConfig.java backend/src/main/java/com/ma/backend/modules/order/ backend/src/test/java/com/ma/backend/modules/order/service/impl/CheckoutServiceImplTest.java backend/src/main/resources/application.properties backend/src/main/resources/application-supabase.properties backend/src/test/resources/application-test.properties .env.example
git commit -m "feat(payment): add configurable expiry properties, scheduling gate, and candidate query (#21)"
```

---

### Task 9: Payment Expiry Service & Scheduled Worker (`PaymentExpiryServiceImpl`, `PaymentExpiryWorker`)

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/payment/dto/PaymentExpiryRunSummary.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/service/PaymentExpiryService.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/service/impl/PaymentExpiryServiceImpl.java`
- Create: `backend/src/main/java/com/ma/backend/modules/payment/worker/PaymentExpiryWorker.java`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/service/impl/PaymentExpiryServiceImplTest.java`

**Step 1: Write failing unit tests in `PaymentExpiryServiceImplTest.java`**

Cover:
1. Expires overdue `PAYMENT_PENDING` order: locks order, marks `PENDING` `payment_transactions` `EXPIRED` + writes `payment_status_history(PENDING -> EXPIRED, EXPIRY_WORKER)`, calls `inventoryReservationService.expireByOrderId`, transitions order `PAYMENT_PENDING -> CANCELLED` + writes `order_status_history`.
2. Skips non-expired orders (when `khqrExpiresAt >= cutoff`) and skips already-`PAID` or already-`CANCELLED` orders cleanly (`skippedCount++`, zero stock mutation, zero history rows).
3. Transient failure (`TransientDataAccessException`) on an order retries up to `maxRetries` with backoff and succeeds on retry; persistent failure records `failedCount++` without aborting remaining orders in the batch!
4. Orphan overdue reservations (not linked to any order) are swept via `inventoryReservationService.expireOverdueReservations()` and included in `PaymentExpiryRunSummary`.
5. Structured log output never includes customer PII, tokens, or raw QR payload strings (only UUIDs and counts).

**Step 2: Run test to verify it fails**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=PaymentExpiryServiceImplTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: FAIL.

**Step 3: Implement `PaymentExpiryRunSummary`, `PaymentExpiryService`, `PaymentExpiryServiceImpl`, and `PaymentExpiryWorker`**

`PaymentExpiryRunSummary.java`:
```java
package com.ma.backend.modules.payment.dto;

public record PaymentExpiryRunSummary(
        int candidatesScanned,
        int ordersExpired,
        int ordersSkipped,
        int ordersFailed,
        int orphanReservationsExpired
) {}
```

`PaymentExpiryServiceImpl.java` design:
- Uses `TransactionTemplate` with `TransactionDefinition.PROPAGATION_REQUIRES_NEW` (matching `ProductServiceImpl.clearDeletedProducts`) so each order expires in its own short PostgreSQL transaction — a crash or error on order #2 never rolls back order #1 and never holds a long-running lock!
- `processExpiredOrders(Instant now)`:
  - `Instant cutoff = now.minus(properties.graceDuration());`
  - Queries bounded candidate batch: `orderRepository.findExpiredPendingOrderIds(OrderStatus.PAYMENT_PENDING, cutoff, PageRequest.of(0, properties.getBatchSize()))`.
  - For each `orderId`, executes `expireSingleOrderWithRetry(orderId, cutoff)`:
    - Retries up to `properties.getMaxRetries()` on `TransientDataAccessException` with exponential backoff (`retryBackoffMs * attempt`).
    - Inside `REQUIRES_NEW` transaction:
      1. `Order order = orderRepository.findByIdForUpdate(orderId).orElse(null);`
      2. Re-check under lock: if `order == null || order.getStatus() != OrderStatus.PAYMENT_PENDING || order.getKhqrExpiresAt() == null || !order.getKhqrExpiresAt().isBefore(cutoff)` -> return `SKIPPED`.
      3. Lock payments: `List<PaymentTransaction> payments = paymentTransactionRepository.findByOrderIdForUpdate(orderId);`
      4. Safety check: if ANY payment has `status == PaymentStatus.PAID`, return `SKIPPED` (never expire an order with a confirmed payment!).
      5. Transition any `PENDING` payment to `PaymentStatus.EXPIRED` (`failedAt = now`, `failureReason = note`), save, and insert `PaymentStatusHistory(PENDING -> EXPIRED, "EXPIRY_WORKER", note)`.
      6. Release/expire active inventory reservations via `inventoryReservationService.expireByOrderId(orderId, note)` (only if active reservations exist; idempotent).
      7. Transition `order.setStatus(OrderStatus.CANCELLED)`, save `order`, and insert `OrderStatusHistory(PAYMENT_PENDING -> CANCELLED, null, note)`.
      8. Return `EXPIRED`.
  - After order batch, runs `int orphanCount = inventoryReservationService.expireOverdueReservations();` in its own `REQUIRES_NEW` call (catching `RuntimeException` and logging cleanly so metrics always report).
  - Logs concise structured summary (IDs and counts only; zero secrets/PII) when any work or failure occurred.

`PaymentExpiryWorker.java`:
```java
package com.ma.backend.modules.payment.worker;

import com.ma.backend.modules.payment.service.PaymentExpiryService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.payment.expiry.enabled", havingValue = "true", matchIfMissing = true)
public class PaymentExpiryWorker {

    private final PaymentExpiryService paymentExpiryService;

    @Scheduled(fixedDelayString = "${app.payment.expiry.poll-interval-ms:60000}")
    public void runExpirySweep() {
        paymentExpiryService.processExpiredOrders(Instant.now());
    }
}
```

**Step 4: Run test to verify it passes**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=PaymentExpiryServiceImplTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: PASS.

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/payment/dto/PaymentExpiryRunSummary.java backend/src/main/java/com/ma/backend/modules/payment/service/PaymentExpiryService.java backend/src/main/java/com/ma/backend/modules/payment/service/impl/PaymentExpiryServiceImpl.java backend/src/main/java/com/ma/backend/modules/payment/worker/ backend/src/test/java/com/ma/backend/modules/payment/service/impl/PaymentExpiryServiceImplTest.java
git commit -m "feat(payment): implement transactional payment expiry service and scheduled worker (#21)"
```

---

### Task 10: Concurrent Multi-Instance Worker Integration Test, Documentation, and PR #2

**Files:**
- Create: `backend/src/test/resources/sql/payment-expiry-schema.sql`
- Create: `backend/src/test/java/com/ma/backend/modules/payment/PaymentExpiryWorkerConcurrencyTest.java`
- Create: `docs/PAYMENT_EXPIRY_WORKER.md`
- Modify: `ReadMe.md`

**Step 1: Write H2 concurrency schema and `PaymentExpiryWorkerConcurrencyTest.java`**

Pattern: mirrors `InventoryReservationConcurrencyTest` (`@SpringBootTest`, `@ActiveProfiles("test")`, `ResourceDatabasePopulator` + `@AfterEach` drop tables).
**H2 Pitfall Note:** `Order.status` uses `@JdbcTypeCode(SqlTypes.NAMED_ENUM)` with `columnDefinition = "order_status_enum"`. In `payment-expiry-schema.sql` (H2 `MODE=PostgreSQL`), declare:
```sql
CREATE TYPE IF NOT EXISTS order_status_enum AS ENUM (
    'PAYMENT_PENDING', 'PAID', 'PROCESSING', 'READY_FOR_PICKUP',
    'DISPATCHED', 'OUT_FOR_DELIVERY', 'DELIVERED', 'CANCELLED', 'REFUNDED'
);
```
and declare `pickup_location VARBINARY`, `destination_location VARBINARY` (null in test rows) and `products.id INT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY`.

Test cases in `PaymentExpiryWorkerConcurrencyTest`:
1. `concurrentWorkersExpireOverdueOrderAndRestoreStockExactlyOnce()`:
   - Seed 1 variant with `stock_quantity = 10`, reserve qty `3` (stock -> `7`), attach to an overdue `PAYMENT_PENDING` order with a `PENDING` `payment_transactions` row.
   - Launch **8 concurrent threads** executing `paymentExpiryService.processExpiredOrders(Instant.now())` simultaneously behind a `CountDownLatch`.
   - Assert total `ordersExpired` across all 8 threads == `1`, remaining threads skipped/saw 0, final `product_variants.stock_quantity == 10` (exact single restoration, zero double-restock!), `orders.status == 'CANCELLED'`, `payment_transactions.status == 'EXPIRED'`, `inventory_reservations.status == 'EXPIRED'`, and `order_status_history` has exactly 1 cancellation entry.
2. `paidAndNonExpiredOrdersAreNeverExpired()`:
   - Seed 1 overdue `PAID` order (with `CONSUMED` reservation, `PAID` payment) and 1 future `PAYMENT_PENDING` order (`expires_at = now + 10m`).
   - Run `processExpiredOrders(Instant.now())`.
   - Assert `ordersExpired == 0`, both orders and stock remain completely unchanged.
3. `repeatedWorkerRunsAreFullyIdempotent()`:
   - Run `processExpiredOrders` twice back-to-back on an expired order; assert second run returns `ordersExpired == 0` and stock remains unchanged.

**Step 2: Run concurrency integration test and full test suite**

Run:
```powershell
Push-Location backend; .\mvnw.cmd test -Dtest=PaymentExpiryWorkerConcurrencyTest; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`.

Then run the full test suite:
```powershell
Push-Location backend; .\mvnw.cmd test; $c = $LASTEXITCODE; Pop-Location; exit $c
```
Expected: `BUILD SUCCESS`, 0 failures, 0 errors, 0 skipped.

**Step 3: Create `docs/PAYMENT_EXPIRY_WORKER.md` and link from `ReadMe.md`**

Document:
- Why `PaymentExpiryWorker` is the single authoritative mechanism and why legacy `fn_release_expired_khqr_orders()` was retired in `V1_7`.
- Exact state transitions (`orders`, `payment_transactions`, `inventory_reservations`, audit history tables).
- Multi-instance row locking (`Order -> Payment -> Reservation -> Variant`), crash-recovery semantics, retry/backoff, and all `PAYMENT_EXPIRY_*` configuration knobs.

**Step 4: Commit, push, and open PR for Issue `#21` targeting `development`**

```powershell
git add backend/src/test/resources/sql/payment-expiry-schema.sql backend/src/test/java/com/ma/backend/modules/payment/PaymentExpiryWorkerConcurrencyTest.java docs/PAYMENT_EXPIRY_WORKER.md ReadMe.md
git commit -m "feat(payment): add concurrent worker integration tests and expiry docs (#21)"
git push -u origin feat/ecom-010-payment-expiry-worker
```
Open PR targeting `development` (`gh pr create --base development --head feat/ecom-010-payment-expiry-worker ...`) linking `Closes #21`.

---

## Verification & Milestone Exit Checklist

- [ ] `V1_6__payment_transactions.sql` and `V1_7__retire_legacy_khqr_expiry_function.sql` pass `FlywayMigrationVerificationTest` and `backend/scripts/verify-schema.sql` assertions.
- [ ] All `PaymentController` & `AdminPaymentController` endpoints match `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md` via `ApiContractDocumentationTest`.
- [ ] All Bakong provider credentials and expiry timings are externalized with zero hardcoded secrets in source or logs.
- [ ] Unit tests mock Bakong Open API (`MockRestServiceServer` + Mockito) covering paid, pending, failed, expired, unauthorized, malformed, timeout, amount/currency/merchant/reference mismatch, replay protection, and untrusted client input rejection.
- [ ] Concurrent multi-threaded worker test proves zero double-restock and strict `PAID` / unexpired order exclusion.
- [ ] Full `.\mvnw.cmd test` passes with 0 failures, 0 errors, 0 skipped on both PRs targeting `development`.
- [ ] Both PRs reviewed and merged into `development` (never self-merged); `#20`, `#21`, and roadmap tracker `#29` updated.
