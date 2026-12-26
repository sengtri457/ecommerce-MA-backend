# Dual Payment Methods (`BAKONG_KHQR` + `CASH_ON_DELIVERY`) Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use `superpowers:executing-plans` to implement this plan task-by-task.

**Goal:** Support two customer checkout payment methods — **Bakong KHQR (`BAKONG_KHQR`)** and **Cash on Delivery (`CASH_ON_DELIVERY`)** — with instant runtime toggling (via Admin Store Settings API and/or `.env` overrides) so Cash on Delivery can be used while Bakong is down and Bakong KHQR can be turned back on anytime with zero code changes or redeployment.

**Architecture:** Introduce a `PaymentMethod` enum (`BAKONG_KHQR`, `CASH_ON_DELIVERY`) and a single additive Flyway migration (`V1_11__payment_methods_and_cod.sql`) that adds payment-method toggles (`bakong_khqr_enabled`, `cash_on_delivery_enabled`, `default_payment_method`) to `store_settings` and relaxes KHQR-only `NOT NULL` constraints on `payment_transactions` for non-KHQR providers. Reuse the existing 9 canonical `order_status_enum` values (zero PostgreSQL enum or Flutter `OrderStatus` breaking changes): `BAKONG_KHQR` orders stay unchanged (`PAYMENT_PENDING` -> `PAID` via Bakong verify with the 5-minute KHQR expiry window from PR #54), while `CASH_ON_DELIVERY` orders enter `PROCESSING` immediately with consumed stock, a `PENDING` COD `PaymentTransaction`, and `khqr_expires_at = NULL` (immune to the expiry worker), settling to `PAID` automatically when delivered.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Data JPA / Hibernate 7.4, PostgreSQL 16 + Flyway (`V1_11`), H2 (`test` profile), JUnit 5 + MockMvc.

---

## Confirmed Decisions

1. **Both payment methods always visible:** `GET /api/v1/storefront/settings` and `POST /api/v1/checkout/preview` return **both** `BAKONG_KHQR` and `CASH_ON_DELIVERY` in `availablePaymentMethods` with `enabled: true/false`, `isDefault`, and `unavailableReason` so clients can display a disabled/unavailable state cleanly.
2. **COD customer self-cancellation:** Customers can cancel a `CASH_ON_DELIVERY` order while it is still `PROCESSING` (before `READY_FOR_PICKUP` / dispatch).
3. **One PR per task targeting `development`:** Each task (1–7) is delivered on its own feature branch off `development` with a Pull Request targeting `development` only (never `main`). Every commit includes `Co-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>`.

---

## Architecture & Lifecycle Design

### Runtime Toggling Precedence
1. **Database runtime switch (`store_settings` + Admin API — zero restart):**
   - `PUT /api/v1/admin/settings` (optional toggle fields for backward compatibility)
   - `PATCH /api/v1/admin/settings/payment-methods` (`{ bakongKhqrEnabled, cashOnDeliveryEnabled, defaultPaymentMethod }`)
   - Enforces at least one enabled method and that `defaultPaymentMethod` is enabled.
2. **Optional environment-variable override (`PaymentMethodProperties`, `app.payment.methods.*`):**
   - `APP_PAYMENT_BAKONG_ENABLED` (nullable `Boolean`, unset by default)
   - `APP_PAYMENT_COD_ENABLED` (nullable `Boolean`, unset by default)
   - `APP_PAYMENT_DEFAULT_METHOD` (nullable `String`, unset by default)
   - When unset (default), DB `store_settings` is authoritative; when set in `.env`, env overrides DB immediately.

### Order Lifecycle Comparison

| Stage | `BAKONG_KHQR` | `CASH_ON_DELIVERY` |
|---|---|---|
| Checkout preview / place-order | Rejected (`409 PAYMENT_METHOD_UNAVAILABLE`) if disabled | Rejected (`409 PAYMENT_METHOD_UNAVAILABLE`) if disabled |
| Initial `Order.status` | `PAYMENT_PENDING` | `PROCESSING` |
| Inventory reservation | `ACTIVE` hold for 5m TTL; consumed on Bakong `PAID` | Reserved and immediately `CONSUMED` at checkout |
| `orders.khqr_expires_at` | `now + 5m` (swept by `PaymentExpiryWorker`) | `NULL` (never auto-expired) |
| `payment_transactions` row | Created on `/payments/khqr/initiate` (`PENDING`) | Created at `placeOrder` (`provider=CASH_ON_DELIVERY`, `status=PENDING`, KHQR columns `NULL`) |
| Payment confirmation | `POST /api/v1/payments/khqr/verify/{orderId}` -> `PAID` | Automatic on Admin `deliver` -> `PAID` (`providerTransactionId = "COD-" + orderNumber`) |
| Customer self-cancel | Allowed in `PAYMENT_PENDING` | Allowed in `PROCESSING` (before `READY_FOR_PICKUP`); atomically restocks items, cancels COD payment, releases promo |
| Admin cancel | Unchanged | In `PROCESSING`/`READY_FOR_PICKUP`: restocks unshipped items, marks COD payment `FAILED`, releases promo |
| Refund eligibility | `PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DELIVERED` | `DELIVERED` only (7 days from `deliveredAt`) |
| Verified reviews | Eligible at `PAID` or `DELIVERED` | Automatically eligible only at `DELIVERED` |
| Admin revenue analytics | Counted in `PAID..DELIVERED` | Counted only at `DELIVERED` |

---

## Tasks (1 PR per Task -> `development`)

### Task 1: `PaymentMethod` Enum & `PaymentMethodProperties`
- Create `backend/src/main/java/com/ma/backend/modules/payment/enums/PaymentMethod.java`
- Create `backend/src/main/java/com/ma/backend/modules/payment/config/PaymentMethodProperties.java`
- Modify `backend/src/main/java/com/ma/backend/modules/payment/config/PaymentConfig.java`
- Modify `backend/src/main/resources/application.properties`, `backend/src/main/resources/application-supabase.properties`, `.env.example`
- Create `backend/src/test/java/com/ma/backend/modules/payment/enums/PaymentMethodTest.java`
- Verify: `.\mvnw.cmd test -Dtest=PaymentMethodTest,ProfileConfigurationTest,BackendApplicationTests`

### Task 2: Additive Flyway Migration `V1_11__payment_methods_and_cod.sql` & Entity Updates
- Create `backend/src/main/resources/db/migration/V1_11__payment_methods_and_cod.sql`
- Modify `StoreSettings.java`, `PaymentTransaction.java`
- Modify `backend/src/test/resources/sql/ecommerce-e2e-schema.sql`, `backend/src/test/resources/sql/payment-expiry-schema.sql`
- Modify `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`
- Verify: `.\mvnw.cmd test -Dtest=FlywayMigrationVerificationTest`

### Task 3: Store Settings Payment Method Resolution & Live Admin Toggle API
- Create `PaymentMethodOptionResponse.java`, `UpdatePaymentMethodsRequest.java`
- Modify `PublicStoreSettingsResponse.java`, `AdminStoreSettingsResponse.java`, `UpdateStoreSettingsRequest.java`
- Modify `StoreSettingsService.java`, `StoreSettingsServiceImpl.java`, `AdminStoreSettingsController.java`
- Modify `StoreSettingsServiceImplTest.java`
- Verify: `.\mvnw.cmd test -Dtest=StoreSettingsServiceImplTest`

### Task 4: Checkout Preview & Place Order Support for `BAKONG_KHQR` and `CASH_ON_DELIVERY`
- Modify `CheckoutPreviewRequest.java`, `PlaceOrderRequest.java`, `CheckoutPreviewResponse.java`, `CheckoutServiceImpl.java`
- Modify `CheckoutServiceImplTest.java`, `CheckoutControllerTest.java`
- Verify: `.\mvnw.cmd test -Dtest=CheckoutServiceImplTest,CheckoutControllerTest`

### Task 5: COD Order Lifecycle (Delivery Cash Collection, Cancellation Restock, Refund & KHQR Guards)
- Modify `OrderServiceImpl.java`, `RefundServiceImpl.java`, `BakongPaymentServiceImpl.java`
- Modify `OrderServiceImplTest.java`, `RefundServiceImplTest.java`, `BakongPaymentServiceImplTest.java`
- Verify: `.\mvnw.cmd test -Dtest=OrderServiceImplTest,RefundServiceImplTest,BakongPaymentServiceImplTest`

### Task 6: Accurate Paid Revenue Analytics for COD in `AdminDashboardServiceImpl`
- Modify `OrderRepository.java`, `OrderItemRepository.java`, `AdminDashboardServiceImpl.java`
- Modify `AdminDashboardServiceImplTest.java`
- Verify: `.\mvnw.cmd test -Dtest=AdminDashboardServiceImplTest`

### Task 7: End-to-End Integration Tests, API Contract, & Flutter Integration Docs
- Modify `CustomerEcommerceJourneyIntegrationTest.java`
- Modify `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md` (required for `ApiContractDocumentationTest`)
- Modify `docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md`, `docs/ORDER_LIFECYCLE_STATE_MACHINE.md`, `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`
- Verify: `.\mvnw.cmd test -Dtest=ApiContractDocumentationTest,FlywayMigrationVerificationTest,CustomerEcommerceJourneyIntegrationTest` and full `.\mvnw.cmd test`
