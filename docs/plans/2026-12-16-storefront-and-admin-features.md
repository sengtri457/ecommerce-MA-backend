# Storefront & Admin Features Implementation Plan

**Goal:** Deliver the remaining customer storefront and admin management modules (`Wishlist`, `Verified-Purchase Product Reviews`, `Promotions & Checkout Coupons`, `CMS Home Banners & Store Settings`, and `Admin Dashboard Analytics #25`) cleanly on top of `development` (`56b673f`).

**Architecture:**
- Reuse pre-existing Flyway tables (`user_wishlist`, `product_reviews`, `promotions`, `promotion_usages`, `home_banners`, `store_settings`) and RLS guardrails (`V1`–`V1_8`), adding only additive reporting indexes (`V1_9__analytics_reporting_indexes.sql`).
- Enforce verified-purchase reviews (`OrderStatus.PAID` or `OrderStatus.DELIVERED` only -> `403 Forbidden` otherwise) and sync `products.rating` / `products.review_count` deterministically in application transactions so H2 (`test`) and PostgreSQL (`trg_sync_product_rating`) behave identically.
- Accept JSON `imageUrl` only for Admin CMS Banners, read active `exchangeRateKhr` dynamically in `CheckoutServiceImpl` from `StoreSettingsService`, and compute all Admin Analytics via database aggregation with explicit UTC+7 (`Asia/Phnom_Penh`) boundary rules.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Data JPA / Hibernate 7.4, Spring Security, PostgreSQL 16 + PostGIS, Flyway (`V1`–`V1_9`), H2 (`test` profile), JUnit 5 + MockMvc.

---

## Phase 1 — Storefront Engagement: Wishlist & Verified-Purchase Product Reviews
- `ForbiddenException` (`403 FORBIDDEN`).
- **Wishlist (`modules/wishlist`):**
  - `GET /api/v1/wishlist` (paginated active non-deleted items)
  - `POST /api/v1/wishlist/{productId}` (`201 Created`, idempotent add)
  - `DELETE /api/v1/wishlist/{productId}` (`204 No Content`, idempotent remove)
  - `GET /api/v1/wishlist/check/{productId}` (`{ "productId", "inWishlist" }`)
- **Reviews (`modules/review`):**
  - `GET /api/v1/catalog/products/{productId}/reviews` (public paginated)
  - `GET /api/v1/catalog/products/{productId}/reviews/summary` (public average, count, 1–5 star distribution)
  - `POST /api/v1/products/{productId}/reviews` (`201 Created`, requires customer order with `PAID` or `DELIVERED` status else `403`, duplicate review -> `409`)
  - `PUT /api/v1/products/{productId}/reviews/{reviewId}` (owner-only update)
  - `DELETE /api/v1/products/{productId}/reviews/{reviewId}` (owner-only delete)
  - `GET /api/v1/admin/reviews` & `DELETE /api/v1/admin/reviews/{reviewId}` (`ROLE_ADMIN` moderation)

## Phase 2 — Promotions & Checkout Coupon Engine
- **Admin Promotions (`modules/promotion`):**
  - `GET /api/v1/admin/promotions`, `GET /api/v1/admin/promotions/{promotionId}`
  - `POST /api/v1/admin/promotions`, `PUT /api/v1/admin/promotions/{promotionId}`
  - `PATCH /api/v1/admin/promotions/{promotionId}/status`
  - `DELETE /api/v1/admin/promotions/{promotionId}` (`409` if used)
- **Customer Validation & Checkout Integration:**
  - `POST /api/v1/promotions/validate`
  - `CheckoutServiceImpl` applies `PERCENTAGE` (capped by `maxDiscountAmount`) and `FIXED_AMOUNT` discounts cleanly, enforces `minOrderAmount`, active window, global `maxUsage`, and per-user `maxUsagePerUser`, records `promotion_usages` atomically, and releases usage on unpaid cancel/expiry (`OrderServiceImpl` + `PaymentExpiryServiceImpl`).

## Phase 3 — CMS Home Banners (`imageUrl` JSON only) & Store Settings
- `SecurityConfig`: permit `GET /api/v1/storefront/**`.
- **Storefront Public (`modules/cms`):**
  - `GET /api/v1/storefront/banners` (active & currently in schedule window, ordered by `displayOrder ASC`)
  - `GET /api/v1/storefront/settings` (`storeName`, `supportEmail`, `supportPhone`, `currency`, `exchangeRateKhr`)
- **Admin CMS (`ROLE_ADMIN`):**
  - `GET/POST/PUT/DELETE /api/v1/admin/banners`, `PATCH /api/v1/admin/banners/{bannerId}/status`, `PATCH /api/v1/admin/banners/reorder`
  - `GET /api/v1/admin/settings`, `PUT /api/v1/admin/settings`
- Wire `CheckoutServiceImpl` to read `exchangeRateKhr` from `StoreSettingsService`.

## Phase 4 — Admin Dashboard Analytics & Reporting (Closes `#25`)
- **Migration (`V1_9__analytics_reporting_indexes.sql`):** Add `idx_orders_status_created_at` and `idx_refund_req_status_completed_at`.
- **Endpoints (`AdminDashboardController`, `ROLE_ADMIN`):**
  - `GET /api/v1/admin/dashboard/analytics?from=YYYY-MM-DD&to=YYYY-MM-DD&timezone=Asia/Phnom_Penh`
  - `GET /api/v1/admin/dashboard/top-products?from=YYYY-MM-DD&to=YYYY-MM-DD&timezone=Asia/Phnom_Penh&limit=10`
- **Formulas:** Recognized paid statuses (`PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DISPATCHED`, `OUT_FOR_DELIVERY`, `DELIVERED`); `netSales = grossSales - completedRefundAmount`; `averageOrderValue = paidOrders > 0 ? grossSales / paidOrders : 0.00`; boundary `[from.atStartOfDay(zone), to.plusDays(1).atStartOfDay(zone))`.

## Verification Commands
- Local test suite: `cd backend; .\mvnw.cmd test`
- PostgreSQL + PostGIS CI: `.github/workflows/backend-ci.yml` (`Maven Build & Test` + `PostgreSQL 16 + PostGIS Flyway Verify`).
