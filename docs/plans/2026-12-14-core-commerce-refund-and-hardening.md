# Core Commerce Refund & Production Hardening Plan

**Goal:** Complete the core e-commerce API lifecycle (**Login -> Catalog -> Cart -> Checkout -> Bakong KHQR Payment -> Customer Refund**) and harden transactional safety, error handling, admin visibility, and CI quality gates instead of expanding into Delivery/Courier (`#22`–`#24`) or Webhooks (`#26`).

**Architecture:**
- Keep existing `OrderStatus` PostgreSQL enum values untouched to preserve Flyway compatibility (`V1`–`V1_7`), adding an additive `V1_8__refund_requests_and_payment_refund_status.sql` migration for `refund_requests` and `PaymentStatus.REFUNDED`.
- Enforce strict pessimistic lock ordering across every multi-table transaction (`users -> orders -> payment_transactions -> refund_requests -> product_variants` ordered by `UUID::toString`) and keep the Spring bean graph acyclic (`OrderService -> RefundService -> Repositories`).
- Ship all 3 phases as atomic commits on `feat/core-commerce-refunds-and-hardening` targeting `development`.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Jackson 3 (`tools.jackson.databind`), Hibernate 7, Flyway, PostgreSQL 16 + PostGIS, H2 (`MODE=PostgreSQL` for `test` profile), GitHub Actions Maven CI.

---

## Phase 1: Customer & Admin Refund Engine
- **Schema (`V1_8`):** Extend `payment_transactions.status` CHECK constraint to include `'REFUNDED'` and create `refund_requests` with RLS, partial unique indexes (`uq_refund_req_active_order`, `uq_refund_req_customer_idempotency`, `uq_refund_req_payout_ref`), and check constraints.
- **Customer Endpoints (`CustomerRefundController`):**
  - `POST /api/v1/orders/{orderId}/refund-request` (`Idempotency-Key`, 7-day configurable refund window, eligible order statuses `PAID | PROCESSING | READY_FOR_PICKUP | DELIVERED`)
  - `GET /api/v1/orders/{orderId}/refund-request`
  - `GET /api/v1/refunds` (paginated customer refund history)
- **Admin Endpoints (`AdminRefundController`, `ROLE_ADMIN`):**
  - `GET /api/v1/admin/refunds`, `GET /api/v1/admin/refunds/{refundId}`
  - `POST /api/v1/admin/refunds/{refundId}/approve` (`REQUESTED -> APPROVED`)
  - `POST /api/v1/admin/refunds/{refundId}/reject` (`REQUESTED | APPROVED -> REJECTED`)
  - `POST /api/v1/admin/refunds/{refundId}/complete` (`APPROVED -> COMPLETED`, unique `payoutReference`, optional inventory restock, syncs `PaymentTransaction` to `REFUNDED` and `Order` to `REFUNDED`)
- **Harmonization:** `OrderServiceImpl.refundOrder` delegates through `RefundService.completeDirectAdminRefund` so direct admin refunds also record `refund_requests`, mark payment `REFUNDED`, and restock unshipped items.
- **Verification:** Unit tests (`RefundServiceImplTest`, `RefundControllerTest`, `OrderServiceImplTest`, `FlywayMigrationVerificationTest`) + full HTTP E2E tests in `CustomerEcommerceJourneyIntegrationTest`.

## Phase 2: Core Audit Fixes & Production Hardening
- Fix missing `@Transactional` on `CatalogServiceImpl.reorderCategories`.
- Fix `PaymentExpiryServiceImpl` orphan sweep so `grace-seconds` applies consistently (`InventoryReservationRepository.findExpiredOrphanActiveForUpdate(cutoff)` sweeps only unattached `orderId IS NULL` reservations past `cutoff`).
- Harden `GlobalExceptionHandler` with proper 4xx mappings (`400` malformed JSON / missing param or header / `IllegalArgumentException`, `405` method not allowed, `413` max upload exceeded, `415` unsupported media type, `429` `RateLimitExceededException`).
- Add HTTP connect/read timeouts to `StorageConfig` (`supabase.connect-timeout-ms`, `supabase.read-timeout-ms`).
- Add `RequestIdFilter` (`X-Request-ID` validation/generation + SLF4J MDC) and explicit security headers (`X-Content-Type-Options`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Cache-Control`) in `SecurityConfig`.
- Add `PaymentVerificationRateLimiter` cooldown guard (`app.payment.verify.cooldown-ms`) on customer `POST /api/v1/payments/khqr/verify/{orderId}`.

## Phase 3: Core Admin Visibility, CI Gate, Docs & Backlog Cleanup
- Add `GET /api/v1/admin/users` (`AdminUserFilterRequest`), `GET /api/v1/admin/payments` (`AdminPaymentFilterRequest`), and `GET /api/v1/admin/dashboard/summary` (`AdminDashboardController`).
- Add `.github/workflows/backend-ci.yml` to run `./mvnw -B test` on `push` and `pull_request` to `development`.
- Update `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`, `ApiContractDocumentationTest`, `backend/scripts/verify-schema.sql`, `.env.example`, and `ReadMe.md`.
- Close completed issues (`#12`–`#21`), close descoped delivery/webhook issues (`#22`–`#24`, `#26`) as `not planned`, and update `#25`, `#27`, `#28`, `#29`.
