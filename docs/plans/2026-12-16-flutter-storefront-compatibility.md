# Flutter Storefront Compatibility Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Add the 4 Flutter storefront compatibility enhancements tracked in GitHub Issue `#46` (`[ECOM-018]`) so `sengtri457/Ecormmerce_MA` integrates cleanly with zero N+1 workarounds.

**Architecture:** All 4 additions extend existing DTOs, repositories, services, and controllers (`wishlist`, `review`, `user`, `cart`) without altering any Flyway database schema (`V1`–`V1_9`). Each task follows TDD (unit test + implementation + API contract docs + HTTP E2E verification).

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Data JPA / Hibernate 7.4, MapStruct 1.6.3, JUnit 5 + MockMvc, H2 (`test` profile) + PostgreSQL 16 CI.

---

### Task 1: Active `variants` on `WishlistItemResponse` (`#46`)

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/wishlist/dto/response/WishlistItemResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/wishlist/service/impl/WishlistServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/wishlist/service/impl/WishlistServiceImplTest.java`

**Implementation:**
- Add `private List<ProductVariantResponse> variants;` to `WishlistItemResponse`.
- Filter active non-deleted variants in `WishlistServiceImpl.toResponse(WishlistItem)`, map to `ProductVariantResponse`, compute `inStock` from them, and set `.variants(activeVariants)`.
- Verify with `.\mvnw.cmd test -Dtest=WishlistServiceImplTest`.

---

### Task 2: Customer Product Review Eligibility & Existing Review (`#46`)

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/review/dto/response/CustomerProductReviewStatusResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/review/repository/ProductReviewRepository.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/review/service/ReviewService.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/review/service/impl/ReviewServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/review/controller/CustomerReviewController.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/review/service/impl/ReviewServiceImplTest.java`

**Implementation:**
- Add `Optional<ProductReview> findByProductIdAndUserId(Integer productId, UUID userId);` to `ProductReviewRepository`.
- Add `GET /api/v1/products/{productId}/reviews/me` returning `{ productId, eligibleToReview, hasReviewed, review }`, where `eligibleToReview` checks `PAID` or `DELIVERED` order ownership (`ELIGIBLE_REVIEW_ORDER_STATUSES`).
- Verify with `.\mvnw.cmd test -Dtest=ReviewServiceImplTest`.

---

### Task 3: Profile Header Live Counts on `/api/v1/users/me` (`#46`)

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/user/dto/response/UserResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/mapper/UserMapper.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/order/repository/OrderRepository.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/wishlist/repository/WishlistRepository.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/service/impl/UserServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/user/service/impl/UserServiceImplTest.java`

**Implementation:**
- Add `ordersCount`, `wishlistCount`, `addressesCount` (`Long`) to `UserResponse` and ignore in `UserMapper`.
- Add `long countByCustomerId(UUID customerId)` on `OrderRepository` and `countActiveByUserId(UUID userId)` on `WishlistRepository`.
- Populate all 3 counts on `UserServiceImpl.getCurrentUserProfile()` and `updateCurrentUserProfile()` (leaving them `null` on admin list/detail methods).
- Verify with `.\mvnw.cmd test -Dtest=UserServiceImplTest`.

---

### Task 4: Shopping Bag `PATCH /api/v1/cart/select-all` & `originalPrice` (`#46`)

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/dto/response/CartItemResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/service/CartService.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/service/impl/CartServiceImpl.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/cart/controller/CartController.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/cart/service/impl/CartServiceImplTest.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/cart/controller/CartControllerTest.java`

**Implementation:**
- Add `private BigDecimal originalPrice;` to `CartItemResponse` and populate from `product.getOriginalPrice()` (falling back to `unitPrice`).
- Add `@Transactional CartResponse selectAllItems(boolean selected)` and expose `PATCH /api/v1/cart/select-all?selected=true|false` on `CartController`.
- Verify with `.\mvnw.cmd test -Dtest=CartServiceImplTest,CartControllerTest`.

---

### Task 5: Contract Docs, E2E Integration Assertions, PR & CI Verification (`#46`)

**Files:**
- Modify: `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`
- Modify: `backend/src/test/java/com/ma/backend/e2e/StorefrontAndAdminJourneyIntegrationTest.java`

**Verification Commands:**
- Full test suite: `cd backend; .\mvnw.cmd test` -> expected `0` failures, `0` errors, `0` skipped.
- Push `feat/flutter-storefront-compatibility`, open PR with `Closes #46` targeting `development`, and confirm both GitHub Actions CI jobs (`Maven Build & Test` + `PostgreSQL 16 + PostGIS Flyway Verify`) pass GREEN.
