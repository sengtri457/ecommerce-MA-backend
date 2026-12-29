# Flutter Mobile Integration Guide (`Ecormmerce_MA` ↔ `ecommerce-MA-backend`)

This guide defines the verified REST API contract, environment setup, DTO mappings, and post-payment UX rules for connecting the [`sengtri457/Ecormmerce_MA`](https://github.com/sengtri457/Ecormmerce_MA) Flutter app (`main` @ `0674b9c`) to `ecommerce-MA-backend`.

---

## 1. Scope & Post-Payment Journey

Customer mobile commerce supports **Bakong KHQR** (`BAKONG_KHQR`) and **Cash on Delivery** (`CASH_ON_DELIVERY`), toggled live by the backend without app redeployment:

```text
Auth -> Browse -> Wishlist -> Shopping Bag -> Promo -> Checkout (select Bakong KHQR or Cash on Delivery)
  -> BAKONG_KHQR: KhqrPaymentScreen -> Payment Successful (PAID) -> Estimated Ship Date -> Refund Policy / Request
  -> CASH_ON_DELIVERY: Order Confirmed (PROCESSING) -> Estimated Ship Date -> Cancel (while PROCESSING) / Deliver (PAID) -> Review & Refund Request
```

- **Shipping Fee Calculation:** Server-side standard fee is `\$2.50` (`USD`), automatically waived (`\$0.00`) when selected item subtotal is `>= \$100.00`.
- **Ship Date Display (Date Only):** Checkout previews and orders return `estimatedShipDate` (`YYYY-MM-DD`, auto-calculated as `+2` business days Mon–Fri in `Asia/Phnom_Penh`).
- **Explicit Exclusions (Do NOT implement in mobile):**
  - No live delivery tracking, courier GPS location map, or real-time dispatch tracking (`delivery_tracking_logs` and courier endpoints are excluded from mobile scope).
  - No saved credit/debit cards (payment is **Bakong KHQR** or **Cash on Delivery** per checkout).
  - No push notifications service or payment webhooks.

---

## 2. Environment, Networking & Local Dev Seeding

### Base URLs by Target Runtime
| Target Environment | Base URL | Notes |
|---|---|---|
| **Android Emulator** | `http://10.0.2.2:8080/api/v1` | `10.0.2.2` maps to host loopback on Android emulators |
| **iOS Simulator / macOS** | `http://localhost:8080/api/v1` | Direct loopback |
| **Physical Device (LAN)** | `http://<HOST_LAN_IP>:8080/api/v1` | Ensure Windows/macOS firewall allows port `8080` |
| **Flutter Web / `device_preview` Browser** | `http://localhost:8080/api/v1` | Add browser origin to `APP_CORS_ALLOWED_ORIGINS` |

- **CORS (`CorsConfig.java`):** Default allowed origins are `http://localhost:5173,http://localhost:3000,http://localhost:9000`. Override via `APP_CORS_ALLOWED_ORIGINS` if running Flutter Web on another port; `http://localhost:*` allows any local port (local development only).
- **Local Docker Database Port Note:** If a native PostgreSQL instance already occupies port `5432` on Windows, run Docker Compose with `DB_PORT=5433`.
- **Seed Realistic Catalog Data for Dev Testing:**
  Start PostgreSQL (`docker compose up -d`), run the backend once so Flyway applies `V1`–`V1_9`, then run the idempotent seed script from the repository root:
  ```powershell
  .\backend\scripts\seed-dev-catalog.ps1
  ```
  This populates 4 departments, 9 categories, 11 subcategories, 12 products with images and `XS`–`XL` variants, 3 active hero banners, promo codes `FIRST20` & `VIP10`, `store_settings`, and an optional dev customer account.

---

## 3. Supabase Auth & `dio` Client Setup

Mobile clients connect using `app.security.mode=supabase-jwt` (`--spring.profiles.active=supabase`).

1. **Dependencies (`pubspec.yaml`):** Add `dio` and `supabase_flutter`.
2. **Sign Up Metadata (`SignUpScreen`):** Pass the user's full name in Supabase Auth metadata so `UserProvisioningServiceImpl` automatically populates `public.users.full_name` on the first authenticated API call:
   ```dart
   await Supabase.instance.client.auth.signUp(
     email: email.trim(),
     password: password,
     data: {
       'full_name': fullName.trim(),
     },
   );
   ```
3. **`dio` Bearer Interceptor:**
   ```dart
   dio.interceptors.add(
     InterceptorsWrapper(
       onRequest: (options, handler) {
         final token = Supabase.instance.client.auth.currentSession?.accessToken;
         if (token != null && token.isNotEmpty) {
           options.headers['Authorization'] = 'Bearer $token';
         }
         handler.next(options);
       },
     ),
   );
   ```
4. **Public vs Authenticated Endpoints:**
   - **Public (`permitAll`):** `GET /api/v1/catalog/**` and `GET /api/v1/storefront/**` work for guest browsing without a JWT.
   - **Authenticated (`Bearer <JWT>`):** Profile, addresses, wishlist, bag, promo validation, product review submission (`/reviews/me`, `POST/PUT/DELETE`), checkout, orders, Bakong KHQR, and refunds.
5. **Local `dev-basic` Note:** Customer-owned routes extract a UUID from `Principal.getName()` via `CurrentUserService`. Because default `dev-basic` username `customer` is not a UUID, always test authenticated mobile flows using the `supabase` profile with real Supabase JWTs.

### 3.1 Google Sign-In (Android & iOS)

Native mobile Google Sign-In (`google_sign_in` v6) obtains Google's `idToken` / `accessToken` and exchanges them via `supabase.auth.signInWithIdToken(provider: OAuthProvider.google, idToken: idToken, accessToken: accessToken)` (with **Skip nonce checks ON** in Supabase Dashboard; see the guide below for nonce-capable `google_sign_in` v7+ migrations). Immediately call `GET /api/v1/users/me` after sign-in to hydrate the customer profile, `authProvider`, and `linkedProviders`.

- **UI rule:** Hide **"Change Password"** in account/profile settings when `!user.linkedProviders.contains('EMAIL')` (Google-only accounts have no Supabase password).
- **Dual sign-out:** Call both `googleSignIn.signOut()` and `supabase.auth.signOut()`.
- **Full setup runbook:** See [`GOOGLE_LOGIN_END_TO_END_GUIDE.md`](GOOGLE_LOGIN_END_TO_END_GUIDE.md) for Google Cloud Console OAuth Client IDs, SHA-1 setup, iOS `Info.plist`, complete `GoogleAuthService` Dart snippet, Apple App Store Guideline 4.8 note, and troubleshooting.

---

## 4. Response Envelopes & HTTP Error Handling

Every endpoint wraps payloads in one of three JSON envelopes (`docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`):

- **`SuccessResponse<T>`:** `{ "statusCode": 200, "message": "...", "timestamp": "...", "payload": T }`
- **`PaginationResponse<T>`:** Request query uses **0-based** `?page=0&size=20&sort=createdAt,desc`; response returns **1-based** `"page": 1`, `"size"`, `"totalElements"`, `"totalPages"`, `"hasNext"`, `"hasPrevious"`, `"payload": List`.
- **`ErrorResponse`:** `{ "statusCode": 4xx, "message": "...", "error": "ERROR_CODE", "details": { ... }, "timestamp": "...", "path": "..." }`

| HTTP Status | `error` Code | Mobile Handling |
|---|---|---|
| `400` | `VALIDATION_ERROR` / `BAD_REQUEST` | Show field-level validation (`details`) or snackbar (`message`) |
| `401` | `UNAUTHORIZED` | Refresh Supabase session or prompt `SignInScreen(returnOnSuccess: true)` |
| `403` | `FORBIDDEN` | E.g. customer review blocked because order is not `PAID` or `DELIVERED` |
| `404` | `RESOURCE_NOT_FOUND` | Refresh list / handle deleted or unowned item |
| `409` | `CONFLICT` | Out of stock, duplicate review, duplicate refund request, or invalid order state |
| `409` | `PAYMENT_METHOD_UNAVAILABLE` | Selected payment method is temporarily disabled — refresh `availablePaymentMethods` and prompt user to pick an enabled method |
| `429` | `RATE_LIMIT_EXCEEDED` | Respect Bakong KHQR verify 3-second cooldown (`PAYMENT_VERIFY_COOLDOWN_MS=3000`) |

---

## 5. Screen-by-Endpoint Mapping & DTO Field Translations

### Existing `Ecormmerce_MA` Screens

| Flutter Screen / Widget | Backend Endpoint(s) |
|---|---|
| `HomeScreen` | `GET /api/v1/storefront/banners`, `GET /api/v1/storefront/settings`, `GET /api/v1/catalog/departments`, `GET /api/v1/catalog/products/homepage?size=4`, `GET /api/v1/catalog/departments/{departmentId}/products?size=4` |
| `CategoryScreen` | `GET /api/v1/catalog/departments`, `GET /api/v1/catalog/departments/{departmentId}/categories` |
| `ProductListScreen` + `FilterBottomSheet` | `GET /api/v1/catalog/products` (`searchTerm`, `departmentId`, `categoryId`, `subcategoryId`, `minPrice`, `maxPrice`, `sizes`, `colors`, `inStock`, `isNew`, `isFeatured`, `page`, `size`, `sort`), `GET /api/v1/catalog/sizes`, `GET /api/v1/catalog/colors` |
| `ProductDetailScreen` | `GET /api/v1/catalog/products/{id}`, `GET /api/v1/catalog/products?categoryId=...&size=6` (related), `GET /api/v1/wishlist/check/{productId}`, `POST /api/v1/cart/items` (`{variantId, quantity}`) |
| `RateProductBottomSheet` + Reviews | `GET /api/v1/catalog/products/{productId}/reviews`, `GET /api/v1/catalog/products/{productId}/reviews/summary`, `GET /api/v1/products/{productId}/reviews/me`, `POST/PUT/DELETE /api/v1/products/{productId}/reviews` |
| `WishlistScreen` | `GET /api/v1/wishlist?page=0&size=20` (includes active `variants`), `POST /api/v1/wishlist/{productId}`, `DELETE /api/v1/wishlist/{productId}` |
| `ShoppingBagScreen` + `BagOrderSummary` | `GET /api/v1/cart`, `POST /api/v1/cart/items`, `PUT /api/v1/cart/items/{cartItemId}`, `PATCH /api/v1/cart/select-all?selected=true|false`, `POST /api/v1/cart/items/{cartItemId}/move-to-wishlist`, `DELETE /api/v1/cart/items/{cartItemId}`, `POST /api/v1/promotions/validate` (`{code, orderSubtotal}`) |
| `UserProfileScreen` + `ProfileHeader` | `GET /api/v1/users/me` (`ordersCount`, `wishlistCount`, `addressesCount`), `GET /api/v1/storefront/settings` |

### Missing Flutter Workflow Screens to Build (Backend Already Ready)

| New Flutter Screen | Backend Endpoint(s) | Key Purpose |
|---|---|---|
| `CheckoutScreen` | `GET /api/v1/address`, `POST /api/v1/checkout/preview`, `POST /api/v1/checkout/place-order` (`Idempotency-Key`) | Select address and payment method from `availablePaymentMethods` (show disabled options with `unavailableReason`), preview totals + `estimatedShipDate` + `refundWindowDays`, place order |
| `KhqrPaymentScreen` | `POST /api/v1/payments/khqr/initiate`, `POST /api/v1/payments/khqr/verify/{orderId}`, `GET /api/v1/payments/khqr/status/{orderId}` | Render `qrPayload` QR, `expiresAt` countdown, optional `deepLink`, poll payment verification until `PAID` |
| `OrderHistoryScreen` | `GET /api/v1/orders?page=0&size=20` | List customer orders with status badge and `estimatedShipDate` |
| `OrderDetailScreen` | `GET /api/v1/orders/{orderId}`, `POST /api/v1/orders/{orderId}/cancel`, `POST /api/v1/orders/{orderId}/pay-on-delivery` | Show items, totals, **`estimatedShipDate`**, **`refundPolicySummary` / `refundEligibleUntil`**, and Cancel/Refund actions |
| `RefundRequestScreen` | `POST /api/v1/orders/{orderId}/refund-request` (`Idempotency-Key`), `GET /api/v1/orders/{orderId}/refund-request`, `GET /api/v1/refunds` | Submit and inspect refund status (`REQUESTED`, `APPROVED`, `REJECTED`, `COMPLETED`) |
| `SavedAddressesScreen` | `GET/POST/PUT/DELETE /api/v1/address`, `PATCH /api/v1/address/{addressId}/default` | Manage saved addresses (must capture **`recipientName`** and **`phone`**) |
| `EditProfileScreen` | `PUT /api/v1/users/me`, `DELETE /api/v1/users/me` | Update `fullName`, `phoneNumber`, `avatarUrl`; delete the account |

### DTO Field Translation Table (`Ecormmerce_MA` ↔ Backend)

| Flutter Model / UI Field | Backend Field | Conversion / Integration Rule |
|---|---|---|
| `Product.id` (`int`) | `ProductResponse.id` (`Integer`) | Matches `int` directly |
| `Product.price` (`double`) | `ProductResponse.basePrice` | Map `basePrice` -> `price` (and `variants[].priceOverride ?? basePrice` per selected variant) |
| `Product.images` (`List<String>`) | `ProductResponse.images[].imageUrl` | Extract `imageUrl` ordered by `displayOrder` |
| `HomeScreen` tab slug `'accessory'` | Seeded department slug `'accessories'` | Normalize `'accessory'` -> `'accessories'` or key tabs off `/api/v1/catalog/departments` |
| `UserAddress` form fields | `AddressRequest` | Backend **requires** non-blank `recipientName` and `phone` (used for checkout order snapshots) alongside `label`, `street`, `city`, `country` |
| `ShoppingBagScreen` totals | `CartResponse` | Use `estimatedSubtotal`, `estimatedShippingFee`, `freeShippingThreshold`, `estimatedTotal`, and item `originalPrice` |
| `WishlistScreen` size picker | `WishlistItemResponse.variants` | Map selected `size`/`colorName` -> `variants[].id` (`variantId`) when calling `POST /api/v1/cart/items` |
| `ProfileHeader` counters | `UserResponse` | Read `ordersCount`, `wishlistCount`, `addressesCount` directly from `GET /api/v1/users/me` |
| Ship Date & Refund Policy | `PublicStoreSettingsResponse`, `Checkout*`, `Order*` | Show `estimatedShipDate` (`"YYYY-MM-DD"`), `estimatedShipBusinessDays`, `refundWindowDays`, `refundPolicySummary`, `refundEligibleUntil` |

---

## 6. Checkout, Dual Payment Flow (`BAKONG_KHQR` / `CASH_ON_DELIVERY`), Ship Date & Refund Flow

1. **Payment Method Discovery & Selection:**
   - Read `defaultPaymentMethod` and `availablePaymentMethods` from `GET /api/v1/storefront/settings` and `POST /api/v1/checkout/preview`.
   - Always render **both** `BAKONG_KHQR` and `CASH_ON_DELIVERY`. Disable selection for any item with `enabled == false` and display its `unavailableReason` (e.g., *"Bakong KHQR is temporarily unavailable. Please use Cash on Delivery."*).
   - Pass the selected `paymentMethod` in both `POST /api/v1/checkout/preview` and `POST /api/v1/checkout/place-order`. If omitted, the server picks `defaultPaymentMethod`.
2. **Checkout (`Idempotency-Key`):**
   - Generate one UUID v4 `Idempotency-Key` per checkout submission attempt and reuse it across network retries; regenerate only when the cart/address/promo/payment method inputs change or a new order starts.
   - Call `POST /api/v1/checkout/place-order` with header `Idempotency-Key: <uuid>` and `{ "shippingAddressId": "...", "promoCode": "...", "paymentMethod": "BAKONG_KHQR" | "CASH_ON_DELIVERY" }`.
   - Branch on the returned `status`:
     - **`PAYMENT_PENDING` (`BAKONG_KHQR`):** navigate to `KhqrPaymentScreen` (step 3).
     - **`PROCESSING` (`CASH_ON_DELIVERY`):** skip KHQR entirely (`paymentExpiresAt` is `null`) and navigate to a **COD Order Confirmed** screen showing order number, total due on delivery, `estimatedShipDate`, and cancellation rule (allowed while `PROCESSING`, before `READY_FOR_PICKUP`).
3. **Bakong KHQR Initiation & Polling State Machine (`BAKONG_KHQR` only):**
   - Immediately call `POST /api/v1/payments/khqr/initiate` with `{ "orderId": "<orderId>" }` (optional `currency`: `"USD"` or `"KHR"`).
   - Render `qrPayload` as a QR code (`qr_flutter`), display `amount` + `currency`, show a live countdown to `expiresAt`, and optionally offer an external button for `deepLink` when non-null.
   - Poll `POST /api/v1/payments/khqr/verify/{orderId}` every **`>= 3` seconds** (matches `PAYMENT_VERIFY_COOLDOWN_MS=3000`; faster calls return `429`). Stop immediately on leaving the screen, timer expiry, or terminal state (`PAID`, `EXPIRED`, `CANCELLED`).
4. **Post-Checkout Confirmation, Cancel, Review & Refund Rules:**
   - Display **`Estimated Ship Date: YYYY-MM-DD`** from `estimatedShipDate` (no live courier map or GPS tracking) and **`refundPolicySummary`** from `/api/v1/storefront/settings`.
   - On `OrderDetailScreen`:
     - **Cancel Order:** enable for `BAKONG_KHQR` when `status == PAYMENT_PENDING`, and for `CASH_ON_DELIVERY` when `status == PROCESSING` (before `READY_FOR_PICKUP`).
     - **Request Refund:** enable whenever `refundEligibleUntil` is present and not expired and no active refund request exists (`BAKONG_KHQR`: `PAID`/`PROCESSING`/`READY_FOR_PICKUP`/`DELIVERED`; `CASH_ON_DELIVERY`: `DELIVERED` only). Generate a fresh UUID `Idempotency-Key` per refund submission attempt.
     - **Rate Product:** `BAKONG_KHQR` orders unlock reviews at `PAID` or `DELIVERED`; `CASH_ON_DELIVERY` orders unlock reviews at `DELIVERED`.

---

## 7. `UserProfileScreen` Adaptation Matrix

| Existing Flutter Row | Action for Backend v1 |
|---|---|
| **Order History** | Wire to `OrderHistoryScreen` (`GET /api/v1/orders`) -> `OrderDetailScreen` (`GET /api/v1/orders/{orderId}`) |
| **Invoices & Receipts** | Point to paid order summary/detail (`GET /api/v1/orders?status=PAID` -> `GET /api/v1/orders/{orderId}`) |
| **Personal Information** | Wire to `EditProfileScreen` (`PUT /api/v1/users/me`) |
| **Saved Addresses** | Wire to `SavedAddressesScreen` (`/api/v1/address/**`, display `addressesCount` from `/api/v1/users/me`) |
| **Payment Methods** | **Remove / Hide** (Bakong KHQR or Cash on Delivery is selected per checkout; no stored card vault) |
| **Notifications** | **Defer / Hide** (no backend notification service) |
| **Customer Concierge** | Wire to bottom sheet/contact card reading `supportEmail` & `supportPhone` from `GET /api/v1/storefront/settings` |
| **Refund Policy** *(add or show under Services/Order Detail)* | Display `refundPolicySummary` & `refundWindowDays` from `GET /api/v1/storefront/settings` |
