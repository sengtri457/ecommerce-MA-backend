# MA E-Commerce: REST API Contract & Implementation Reference

**Standard:** OpenAPI 3.0 / RESTful JSON  
**Backend Stack:** Java 21, Spring Boot 4.1.2, PostgreSQL 16 + PostGIS, Flyway  
**Authoritative Schema:** [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md) & [`DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md`](DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md)

> [!NOTE]
> Every route in **Section 2 (Implemented Endpoints)** maps directly to an active Spring MVC `@RestController` in `backend/src/main/java`. Unimplemented modules appear separately in **Section 3 (Planned Endpoints)** with their backlog issue references.

---

## 1. Global API Conventions

- **Base URL:** `http://localhost:8080/api/v1` (interactive docs at `/scalar`, OpenAPI JSON at `/v3/api-docs`, OpenAPI YAML at `/v3/api-docs.yaml`)
- **Health & Info:** `GET /actuator/health`, `GET /actuator/info` (public)
- **Authentication:**
  - `local` / `default` profile (`app.security.mode=dev-basic`): HTTP Basic dev users (`admin`, `customer`, `staff`). Note that user-owned endpoints calling `CurrentUserService.getUserId()` require a UUID principal.
  - `supabase` profile (`app.security.mode=supabase-jwt`): Bearer JWT issued by Supabase Auth (`Authorization: Bearer <SUPABASE_JWT>`, ES256 JWKS verification + `aud=authenticated` validation). Supports Email/Password and Google OAuth/OIDC sign-in through Supabase Auth (see [`GOOGLE_LOGIN_END_TO_END_GUIDE.md`](GOOGLE_LOGIN_END_TO_END_GUIDE.md)). Authorities are loaded exclusively from `public.users.role` in PostgreSQL.
- **Roles:** `ROLE_ADMIN`, `ROLE_STAFF`, `ROLE_COURIER`, `ROLE_CUSTOMER`
- **Identifier Types:**
  - **`Product` (`products.id`):** `Integer` (`SERIAL`), alongside a secondary `uuidId` (`UUID`).
  - **All other resources** (`Department`, `Category`, `Subcategory`, `ProductImage`, `ProductVariant`, `User`, `UserAddress`): `UUID`.
- **Standard Response Envelopes (`com.ma.backend.common.response`):**
  - **`SuccessResponse<T>`:**
    ```json
    {
      "statusCode": 200,
      "message": "Product retrieved successfully",
      "timestamp": "2026-12-13T15:00:00.000",
      "payload": {}
    }
    ```
  - **`PaginationResponse<T>`:** Query parameter `?page=0` is 0-based (Spring `Pageable`), while response field `page` is 1-based (`page.getNumber() + 1`):
    ```json
    {
      "statusCode": 200,
      "message": "Products retrieved successfully",
      "page": 1,
      "size": 20,
      "totalElements": 1,
      "totalPages": 1,
      "first": true,
      "last": true,
      "empty": false,
      "hasNext": false,
      "hasPrevious": false,
      "timestamp": "2026-12-13T15:00:00.000",
      "payload": []
    }
    ```
  - **`ErrorResponse`** (`400`, `401`, `403`, `404`, `409`, `500`, `503`):
    ```json
    {
      "statusCode": 400,
      "message": "Request validation failed",
      "error": "VALIDATION_ERROR",
      "details": {
        "label": "Label cannot be empty"
      },
      "timestamp": "2026-12-13T15:00:00.000",
      "path": "/api/v1/address"
    }
    ```

---

## 2. Implemented Endpoints

### 2.1 Public Taxonomy (`PublicTaxonomyController`) — Public (`GET /api/v1/catalog/**`)

| Method | Path | ID Type | Description | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/catalog/departments` | — | List all departments ordered by `displayOrder` | Implemented |
| `GET` | `/api/v1/catalog/categories` | — | List all categories | Implemented |
| `GET` | `/api/v1/catalog/categories/{categoryId}` | `UUID` | Get category by ID with subcategories | Implemented |
| `GET` | `/api/v1/catalog/departments/{departmentId}/categories` | `UUID` | List categories in a department | Implemented |
| `GET` | `/api/v1/catalog/subcategories` | — | List all subcategories | Implemented |
| `GET` | `/api/v1/catalog/categories/{categoryId}/subcategories` | `UUID` | List subcategories in a category | Implemented |

Example `GET /api/v1/catalog/departments` (`200 OK`):
```json
{
  "statusCode": 200,
  "message": "Departments retrieved successfully",
  "timestamp": "2026-12-13T15:00:00.000",
  "payload": [
    {
      "id": "a1b2c3d4-e5f6-4a5b-8c9d-0e1f2a3b4c5d",
      "slug": "women",
      "name": "Women",
      "iconUrl": null,
      "displayOrder": 1
    }
  ]
}
```

### 2.2 Public Catalog (`PublicCatalogController`) — Public (`GET /api/v1/catalog/**`)

| Method | Path | ID Type | Query / Request | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/catalog/products` | — | `ProductFilterRequest` + `Pageable` (`page`, `size`, `sort`) | Implemented |
| `GET` | `/api/v1/catalog/products/{id}` | `Integer` | Active product detail with `images`, `variants`, `subcategory` | Implemented |
| `GET` | `/api/v1/catalog/departments/{departmentId}/products` | `UUID` | `size` (int, default `4`, min `1`) | Implemented |
| `GET` | `/api/v1/catalog/products/homepage` | — | `size` (int, default `4`, min `1`) | Implemented |
| `GET` | `/api/v1/catalog/sizes` | — | Distinct available variant sizes | Implemented |
| `GET` | `/api/v1/catalog/colors` | — | Distinct available variant color names | Implemented |

`GET /api/v1/catalog/products` also accepts `sizes`, `colors` (repeat the parameter for several values, exact color names) and `inStock=true`. One variant has to match all of them.

Example `GET /api/v1/catalog/products/{id}` (`200 OK`):
```json
{
  "statusCode": 200,
  "message": "Product retrieved successfully",
  "timestamp": "2026-12-13T15:00:00.000",
  "payload": {
    "id": 101,
    "uuidId": "f47ac10b-58cc-4372-a567-0e02b2c3d479",
    "title": "Minimalist Cashmere Overcoat",
    "brand": "MA Atelier",
    "description": "Double-breasted virgin wool and cashmere blend.",
    "material": "90% Virgin Wool, 10% Cashmere",
    "care": "Dry Clean Only",
    "basePrice": 380.00,
    "originalPrice": 450.00,
    "discountPercent": 15,
    "rating": 4.9,
    "reviewCount": 38,
    "isNew": true,
    "isFeatured": true,
    "createdAt": "2026-12-01T10:00:00Z",
    "updatedAt": "2026-12-01T10:00:00Z",
    "images": [],
    "variants": [],
    "subcategory": {
      "id": "c3d4e5f6-a7b8-4c5d-0e1f-2a3b4c5d6e7f",
      "slug": "coats-trench",
      "name": "Coats & Trench",
      "iconUrl": null
    }
  }
}
```

### 2.3 User Profile (`UserProfileController`) — Authenticated Active User (UUID Principal)

| Method | Path | Request Body | Success Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/users/me` | — | `200 OK` (`SuccessResponse<UserResponse>` including `ordersCount`, `wishlistCount`, `addressesCount`) | Implemented |
| `PUT` | `/api/v1/users/me` | `UserProfileUpdateRequest` (`fullName`, `phoneNumber`, `avatarUrl`) | `200 OK` (`SuccessResponse<UserResponse>`) | Implemented |
| `DELETE` | `/api/v1/users/me` | — | `204 No Content`; `409` (`ACCOUNT_HAS_OPEN_ORDERS`, `ACCOUNT_HAS_OPEN_REFUNDS`); `503` (`ACCOUNT_DELETION_UNAVAILABLE`, nothing changed) | Implemented |

`DELETE /api/v1/users/me` removes the Supabase sign-in, addresses, bag, wishlist and viewed products, and clears the email, name, phone and avatar. Orders (with their delivery address), refunds and reviews stay. It needs `SUPABASE_SERVICE_ROLE_KEY`. Staff accounts are refused.

Example `PUT /api/v1/users/me` request & `200 OK` response:
```json
// Request
{
  "fullName": "Dara Sok",
  "phoneNumber": "+85512345678",
  "avatarUrl": "https://cdn.example.com/avatar.png"
}

// Response
{
  "statusCode": 200,
  "message": "User profile updated successfully",
  "timestamp": "2026-12-13T15:00:00.000",
  "payload": {
    "id": "11111111-1111-1111-1111-111111111111",
    "email": "dara@example.com",
    "fullName": "Dara Sok",
    "phoneNumber": "+85512345678",
    "avatarUrl": "https://cdn.example.com/avatar.png",
    "tier": "Member",
    "role": "ROLE_CUSTOMER",
    "authProvider": "EMAIL",
    "linkedProviders": ["EMAIL"],
    "active": true,
    "ordersCount": 2,
    "wishlistCount": 3,
    "addressesCount": 1,
    "createdAt": "2026-12-13T10:00:00Z",
    "updatedAt": "2026-12-13T15:00:00Z"
  }
}
```

### 2.4 Customer Addresses (`UserAddressController`) — Authenticated Active User (UUID Principal)

Ownership is enforced on every call via `CurrentUserService.getUserId()`.

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/address` | — | `200 OK` (`SuccessResponse<List<AddressResponse>>`) | Implemented |
| `GET` | `/api/v1/address/{addressId}` | `UUID` | `200 OK` (`SuccessResponse<AddressResponse>`) | Implemented |
| `POST` | `/api/v1/address` | — | `AddressRequest` -> `201 Created` (`SuccessResponse<AddressResponse>`) | Implemented |
| `PUT` | `/api/v1/address/{addressId}` | `UUID` | `AddressRequest` -> `200 OK` (`SuccessResponse<AddressResponse>`) | Implemented |
| `DELETE` | `/api/v1/address/{addressId}` | `UUID` | `204 No Content` (`409` if deleting default address) | Implemented |
| `PATCH` | `/api/v1/address/{addressId}/default` | `UUID` | `204 No Content` | Implemented |

Example `POST /api/v1/address` request (`AddressRequest`):
```json
{
  "label": "Home",
  "recipientName": "Sok Dara",
  "phone": "+85512345678",
  "street": "House 12, Street 271",
  "city": "Phnom Penh",
  "country": "Cambodia",
  "postalCode": "12000",
  "isDefault": true,
  "latitude": 11.5564,
  "longitude": 104.9282
}
```

### 2.5 Admin Users (`AdminUserController`) — `ROLE_ADMIN` Only

`AdminUserFilterRequest` supports optional `searchTerm`, `role`, `active`, and `authProvider` (`EMAIL`, `GOOGLE`, `OTHER`). Filtering by `authProvider` matches either the user's primary `auth_provider` column or comma-delimited membership in `linked_providers` (so `authProvider=GOOGLE` returns both Google-only and `EMAIL,GOOGLE` linked users).

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/users` | — | `AdminUserFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<UserResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/users/{userId}` | `UUID` | `200 OK` (`SuccessResponse<UserResponse>`) | Implemented |
| `PATCH` | `/api/v1/admin/users/{userId}/role` | `UUID` | `AdminUserRoleUpdateRequest` (`role`, `reason`) -> `200 OK` | Implemented |
| `PATCH` | `/api/v1/admin/users/{userId}/status` | `UUID` | `AdminUserStatusUpdateRequest` (`active`, `reason`) -> `200 OK` | Implemented |

### 2.6 Admin Taxonomy (`AdminCatalogController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Status | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/taxonomy/tree` | — | `200 OK` -> `List<DepartmentResponse>` with nested categories and subcategories | Implemented |
| `POST` | `/api/v1/admin/departments` | — | `DepartmentRequest` -> `201 Created` | Implemented |
| `PUT` | `/api/v1/admin/departments/{id}` | `UUID` | `DepartmentRequest` -> `200 OK` | Implemented |
| `DELETE` | `/api/v1/admin/departments/{id}` | `UUID` | `204 No Content` | Implemented |
| `PATCH` | `/api/v1/admin/departments/reorder` | — | `ReorderRequest` -> `204 No Content` | Implemented |
| `POST` | `/api/v1/admin/categories` | — | `CategoryRequest` -> `201 Created` | Implemented |
| `PUT` | `/api/v1/admin/categories/{id}` | `UUID` | `CategoryRequest` -> `200 OK` | Implemented |
| `DELETE` | `/api/v1/admin/categories/{id}` | `UUID` | `204 No Content` | Implemented |
| `PATCH` | `/api/v1/admin/categories/reorder/{departmentId}` | `UUID` | `ReorderRequest` -> `204 No Content` | Implemented |
| `POST` | `/api/v1/admin/subcategories` | — | `SubcategoryRequest` -> `201 Created` | Implemented |
| `PUT` | `/api/v1/admin/subcategories/{id}` | `UUID` | `SubcategoryRequest` -> `200 OK` | Implemented |
| `DELETE` | `/api/v1/admin/subcategories/{id}` | `UUID` | `204 No Content` | Implemented |

### 2.7 Admin Products, Images & Variants (`AdminProductController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/products` | — | `ProductFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse`) | Implemented |
| `GET` | `/api/v1/admin/products/{id}` | `Integer` | `200 OK` (`SuccessResponse<ProductResponse>`) | Implemented |
| `POST` | `/api/v1/admin/products` | — | `multipart/form-data` (`ProductMultipartRequest`) -> `201 Created` | Implemented |
| `PUT` | `/api/v1/admin/products/{id}` | `Integer` | `ProductRequest` -> `200 OK` | Implemented |
| `PATCH` | `/api/v1/admin/products/{id}/status` | `Integer` | Query param `isActive` (boolean) -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/{id}` | `Integer` | Soft delete -> `204 No Content` | Implemented |
| `GET` | `/api/v1/admin/products/deleted` | — | `AdminDeletedProductFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse`) | Implemented |
| `PATCH` | `/api/v1/admin/products/{id}/restore` | `Integer` | `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/{id}/permanent` | `Integer` | Hard delete -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/deleted` | — | Purge soft-deleted products -> `200 OK` (`DeletedCountResponse`) | Implemented |
| `POST` | `/api/v1/admin/products/{productId}/images` | `Integer` | `multipart/form-data` (`images`) -> `201 Created` | Implemented |
| `DELETE` | `/api/v1/admin/products/images/{id}` | `UUID` | `204 No Content` | Implemented |
| `PATCH` | `/api/v1/admin/products/{productId}/images/reorder` | `Integer` | `ReorderRequest` -> `204 No Content` | Implemented |
| `POST` | `/api/v1/admin/products/{productId}/variants` | `Integer` | `ProductVariantRequest` -> `201 Created` | Implemented |
| `PUT` | `/api/v1/admin/products/variants/{id}` | `UUID` | `UpdateProductVariantRequest` -> `200 OK` | Implemented |
| `PATCH` | `/api/v1/admin/products/variants/{variantId}/stock` | `UUID` | `StockAdjustmentRequest` -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/variants/{id}` | `UUID` | Soft delete -> `204 No Content` | Implemented |
| `GET` | `/api/v1/admin/products/variants/deleted` | — | `searchTerm` + `Pageable` -> `200 OK` (`PaginationResponse`) | Implemented |
| `PATCH` | `/api/v1/admin/products/variants/{id}/restore` | `UUID` | `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/variants/{id}/permanent` | `UUID` | Hard delete -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/products/variants/deleted` | — | Purge soft-deleted variants -> `200 OK` (`DeletedCountResponse`) | Implemented |

### 2.8 Shopping Cart (`CartController`) — Authenticated Active User (UUID Principal)

`CartResponse` includes `estimatedSubtotal`, `estimatedShippingFee` (`$2.50` standard or `$0.00` when subtotal `<= $0.00` or `>= $100.00`), `freeShippingThreshold`, and `estimatedTotal`.

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/cart` | — | `200 OK` (`SuccessResponse<CartResponse>`) | Implemented |
| `POST` | `/api/v1/cart/items` | — | `AddCartItemRequest` -> `201 Created` (`SuccessResponse<CartResponse>`) | Implemented |
| `PUT` | `/api/v1/cart/items/{cartItemId}` | `UUID` | `UpdateCartItemRequest` -> `200 OK` (`SuccessResponse<CartResponse>`) | Implemented |
| `PATCH` | `/api/v1/cart/select-all` | — | Query param `selected` (`boolean`) -> `200 OK` (`SuccessResponse<CartResponse>` with `originalPrice`) | Implemented |
| `POST` | `/api/v1/cart/items/{cartItemId}/move-to-wishlist` | `UUID` | Atomically add item's product to wishlist and remove from cart -> `200 OK` (`SuccessResponse<CartResponse>`) | Implemented |
| `DELETE` | `/api/v1/cart/items/{cartItemId}` | `UUID` | `200 OK` (`SuccessResponse<CartResponse>`) | Implemented |
| `DELETE` | `/api/v1/cart` | — | `204 No Content` | Implemented |

### 2.9 Checkout (`CheckoutController`) — Authenticated Active User (UUID Principal)

- **Pricing policy (v1):** Server recalculates authoritative `BigDecimal` prices from catalog (`variant.priceOverride ?? product.basePrice`). Shipping is `$0.00` for subtotals `>= $100.00`, otherwise `$2.50` (`USD`, default payment method resolved from `store_settings` / env overrides, exchange rate `4100.00`).
- **Dual payment methods (`BAKONG_KHQR` & `CASH_ON_DELIVERY`):** `CheckoutPreviewRequest` and `PlaceOrderRequest` accept an optional `paymentMethod` (`BAKONG_KHQR` or `CASH_ON_DELIVERY`); `CheckoutPreviewResponse` always returns both options in `availablePaymentMethods` with `enabled`, `isDefault`, and `unavailableReason`. Disabled payment methods return `409 Conflict` (`PAYMENT_METHOD_UNAVAILABLE`). `BAKONG_KHQR` orders enter `PAYMENT_PENDING` with an `ACTIVE` stock reservation and `khqrExpiresAt`; `CASH_ON_DELIVERY` orders enter `PROCESSING` immediately with consumed stock, `khqrExpiresAt = null`, and a `PENDING` COD `PaymentTransaction`.
- **Ship date & refund policy:** `CheckoutPreviewResponse` and `CheckoutOrderResponse` expose auto-calculated `estimatedShipDate` (`YYYY-MM-DD`, `+2` Mon–Fri business days in `Asia/Phnom_Penh`) and `refundWindowDays` (`7` days).
- **Idempotency:** `POST /api/v1/checkout/place-order` requires a per-customer idempotency key via `Idempotency-Key` header or `idempotencyKey` body field. Repeated requests with the same key return the existing order without duplicating orders or stock reservations (and before re-checking payment toggles).

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `POST` | `/api/v1/checkout/preview` | — | `CheckoutPreviewRequest` -> `200 OK` (`SuccessResponse<CheckoutPreviewResponse>`) | Implemented |
| `POST` | `/api/v1/checkout/place-order` | — | `Idempotency-Key` + `PlaceOrderRequest` -> `201 Created` (`SuccessResponse<CheckoutOrderResponse>`) | Implemented |

### 2.10 Customer Orders (`CustomerOrderController`) — Authenticated Active User (UUID Principal)

`OrderSummaryResponse` includes `estimatedShipDate`, and `OrderDetailResponse` exposes `estimatedShipDate`, `refundWindowDays`, and `refundEligibleUntil` (populated for refund-eligible paid statuses on `BAKONG_KHQR` and only when `DELIVERED` anchored on `deliveredAt` for `CASH_ON_DELIVERY`, `null` otherwise; `estimatedShipDate` is `null` on `CANCELLED` and `REFUNDED` orders). Customers may self-cancel `BAKONG_KHQR` orders in `PAYMENT_PENDING`, and `CASH_ON_DELIVERY` orders while in `PROCESSING` (before `READY_FOR_PICKUP`).

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/orders` | — | `OrderFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<OrderSummaryResponse>>`) | Implemented |
| `GET` | `/api/v1/orders/{orderId}` | `UUID` | `200 OK` (`SuccessResponse<OrderDetailResponse>`) | Implemented |
| `POST` | `/api/v1/orders/{orderId}/cancel` | `UUID` | Optional `OrderActionNoteRequest` (`PAYMENT_PENDING` only) -> `200 OK` | Implemented |
| `POST` | `/api/v1/orders/{orderId}/pay-on-delivery` | `UUID` | No body -> `200 OK` (`SuccessResponse<CheckoutOrderResponse>`) | Implemented |

`pay-on-delivery` changes an unpaid KHQR order to `CASH_ON_DELIVERY` (`PROCESSING`). It asks Bakong first: if the QR was already paid, the response is the `PAID` KHQR order, and if Bakong cannot answer the order changes to cash anyway. A QR saved before the switch can still be paid until it expires, so the expiry worker asks Bakong about it once more after that. If it was paid, the order becomes a `BAKONG_KHQR` order again (same status) and the cash payment is closed. If the order was already delivered or cancelled, a line in `statusHistory` says that the customer needs a refund.

### 2.11 Admin Orders (`AdminOrderController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/orders` | — | `OrderFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<OrderSummaryResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/orders/{orderId}` | `UUID` | `200 OK` (`SuccessResponse<OrderDetailResponse>`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/process` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`PROCESSING`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/ready-for-pickup` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`READY_FOR_PICKUP`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/dispatch` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`DISPATCHED`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/out-for-delivery` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`OUT_FOR_DELIVERY`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/deliver` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`DELIVERED`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/cancel` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`CANCELLED`) | Implemented |
| `POST` | `/api/v1/admin/orders/{orderId}/refund` | `UUID` | Optional `OrderActionNoteRequest` -> `200 OK` (`REFUNDED`) | Implemented |

### 2.12 Bakong KHQR Payments (`PaymentController`) — Authenticated Active User (UUID Principal)

- **Authoritative verification:** NBC Bakong Open API uses server-side pull verification (`POST /v1/check_transaction_by_md5` with bearer authentication) rather than an unverified webhook callback. `POST /api/v1/payments/khqr/verify/{orderId}` accepts no payment-proof request body; amount, currency, merchant account ID, bill number, and provider transaction ID uniqueness are validated strictly against the provider response before transitioning order status to `PAID`.
- **Non-KHQR guards:** All KHQR endpoints (`initiate`, `status`, `verify`, and admin `reconcile`) return `400 Bad Request` (`Order payment method is not BAKONG_KHQR.`) for `CASH_ON_DELIVERY` orders. On `deliver` of a `CASH_ON_DELIVERY` order, the `PENDING` COD payment settles automatically to `PAID` (`COD-<orderNumber>`).

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `POST` | `/api/v1/payments/khqr/initiate` | — | `InitiateKhqrPaymentRequest` (`orderId`, optional `currency`) -> `201 Created` (`KhqrPaymentResponse`) | Implemented |
| `GET` | `/api/v1/payments/khqr/status/{orderId}` | `UUID` | `200 OK` (`SuccessResponse<KhqrPaymentResponse>`) | Implemented |
| `POST` | `/api/v1/payments/khqr/verify/{orderId}` | `UUID` | Authoritative Bakong MD5 check -> `200 OK` (`SuccessResponse<KhqrPaymentResponse>`) | Implemented |

### 2.13 Admin Payments (`AdminPaymentController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/payments` | — | `AdminPaymentFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<AdminPaymentSummaryResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/payments/{orderId}` | `UUID` | Redacted provider metadata & history -> `200 OK` (`AdminPaymentDetailResponse`) | Implemented |
| `POST` | `/api/v1/admin/payments/{orderId}/reconcile` | `UUID` | Admin-triggered Bakong reconciliation -> `200 OK` (`AdminPaymentDetailResponse`) | Implemented |

### 2.14 Customer Refunds (`CustomerRefundController`) — Authenticated Active User (UUID Principal)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `POST` | `/api/v1/orders/{orderId}/refund-request` | `UUID` | `Idempotency-Key` + `CreateRefundRequest` -> `201 Created` (`SuccessResponse<RefundResponse>`) | Implemented |
| `GET` | `/api/v1/orders/{orderId}/refund-request` | `UUID` | `200 OK` (`SuccessResponse<RefundResponse>`) | Implemented |
| `GET` | `/api/v1/refunds` | — | Optional `status` + `Pageable` -> `200 OK` (`PaginationResponse<List<RefundResponse>>`) | Implemented |

### 2.15 Admin Refunds (`AdminRefundController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/refunds` | — | `RefundFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<RefundResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/refunds/{refundId}` | `UUID` | `200 OK` (`SuccessResponse<RefundResponse>`) | Implemented |
| `POST` | `/api/v1/admin/refunds/{refundId}/approve` | `UUID` | Optional `AdminRefundReviewRequest` -> `200 OK` (`SuccessResponse<RefundResponse>`) | Implemented |
| `POST` | `/api/v1/admin/refunds/{refundId}/reject` | `UUID` | `AdminRefundRejectRequest` -> `200 OK` (`SuccessResponse<RefundResponse>`) | Implemented |
| `POST` | `/api/v1/admin/refunds/{refundId}/complete` | `UUID` | `CompleteRefundRequest` (`payoutReference`, `restockInventory`) -> `200 OK` (`SuccessResponse<RefundResponse>`) | Implemented |

### 2.16 Admin Dashboard (`AdminDashboardController`) — `ROLE_ADMIN` Only

- **Analytics Formulas & Timezone Policy (`ECOM-014` / `#25`):**
  - Default timezone is `Asia/Phnom_Penh` (UTC+7); day boundaries evaluate `[from 00:00:00, (to + 1 day) 00:00:00)` converted to UTC `Instant`. When `from`/`to` are omitted, the window defaults to the trailing 30 days (max window: 366 days).
  - `grossSales`: `SUM(orders.total_amount)` for recognized paid orders — `BAKONG_KHQR` in `PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DISPATCHED`, `OUT_FOR_DELIVERY`, `DELIVERED`, and `CASH_ON_DELIVERY` only when `DELIVERED` (excluding `PAYMENT_PENDING`, uncollected COD, `CANCELLED`, and `REFUNDED`). Uncollected COD orders remain visible in `totalOrders` and `orderStatusCounts`.
  - `completedRefundAmount`: `SUM(refund_requests.amount)` where `status = 'COMPLETED'` and `completed_at` falls in the requested window.
  - `netSales`: `grossSales - completedRefundAmount`.
  - `averageOrderValue`: `grossSales / paidOrders` (`0.00` when `paidOrders = 0`).

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/dashboard/summary` | — | Optional `lowStockThreshold` (default `5`) -> `200 OK` (`SuccessResponse<AdminCommerceSummaryResponse>`) | Implemented |
| `GET` | `/api/v1/admin/dashboard/analytics` | — | Optional `from`, `to` (`YYYY-MM-DD`), `timezone` -> `200 OK` (`SuccessResponse<AdminSalesAnalyticsResponse>`) | Implemented |
| `GET` | `/api/v1/admin/dashboard/top-products` | — | Optional `from`, `to`, `timezone`, `limit` (`1`–`50`) -> `200 OK` (`SuccessResponse<List<TopProductSalesResponse>>`) | Implemented |

### 2.17 Customer Wishlist (`WishlistController`) — Authenticated Active User (UUID Principal)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/wishlist` | — | `Pageable` -> `200 OK` (`PaginationResponse<List<WishlistItemResponse>>` with active `variants`) | Implemented |
| `POST` | `/api/v1/wishlist/{productId}` | `Integer` | Idempotent add -> `201 Created` (`SuccessResponse<WishlistItemResponse>`) | Implemented |
| `DELETE` | `/api/v1/wishlist/{productId}` | `Integer` | Remove from wishlist -> `204 No Content` | Implemented |
| `GET` | `/api/v1/wishlist/check/{productId}` | `Integer` | `200 OK` (`SuccessResponse<WishlistCheckResponse>`) | Implemented |

### 2.18 Public Product Reviews (`PublicReviewController`) — Public (`GET /api/v1/catalog/**`)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/catalog/products/{productId}/reviews` | `Integer` | `Pageable` -> `200 OK` (`PaginationResponse<List<ReviewResponse>>`) | Implemented |
| `GET` | `/api/v1/catalog/products/{productId}/reviews/summary` | `Integer` | `200 OK` (`SuccessResponse<ProductRatingSummaryResponse>`) | Implemented |

### 2.19 Customer Product Reviews (`CustomerReviewController`) — Authenticated Verified Purchaser (`PAID` or `DELIVERED` Order)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/products/{productId}/reviews/me` | `Integer` | `200 OK` (`SuccessResponse<CustomerProductReviewStatusResponse>`) | Implemented |
| `POST` | `/api/v1/products/{productId}/reviews` | `Integer` | `CreateReviewRequest` -> `201 Created` (`SuccessResponse<ReviewResponse>`, `403` if no `PAID`/`DELIVERED` order, `409` if duplicate) | Implemented |
| `PUT` | `/api/v1/products/{productId}/reviews/{reviewId}` | `Integer`, `UUID` | `UpdateReviewRequest` -> `200 OK` (`SuccessResponse<ReviewResponse>`) | Implemented |
| `DELETE` | `/api/v1/products/{productId}/reviews/{reviewId}` | `Integer`, `UUID` | Owner delete -> `204 No Content` | Implemented |

### 2.20 Admin Product Reviews (`AdminReviewController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/reviews` | — | `AdminReviewFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<ReviewResponse>>`) | Implemented |
| `DELETE` | `/api/v1/admin/reviews/{reviewId}` | `UUID` | Moderation delete + rating sync -> `204 No Content` | Implemented |

### 2.21 Admin Promotions (`AdminPromotionController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/promotions` | — | `AdminPromotionFilterRequest` + `Pageable` -> `200 OK` (`PaginationResponse<List<PromotionResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/promotions/{promotionId}` | `UUID` | `200 OK` (`SuccessResponse<PromotionResponse>`) | Implemented |
| `POST` | `/api/v1/admin/promotions` | — | `PromotionRequest` -> `201 Created` (`SuccessResponse<PromotionResponse>`) | Implemented |
| `PUT` | `/api/v1/admin/promotions/{promotionId}` | `UUID` | `PromotionRequest` -> `200 OK` (`SuccessResponse<PromotionResponse>`) | Implemented |
| `PATCH` | `/api/v1/admin/promotions/{promotionId}/status` | `UUID` | Query param `isActive` -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/promotions/{promotionId}` | `UUID` | `204 No Content` (`409` if already used) | Implemented |

### 2.22 Storefront Promotions (`PromotionController`) — Authenticated Active User (UUID Principal)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `POST` | `/api/v1/promotions/validate` | — | `ValidatePromotionRequest` -> `200 OK` (`SuccessResponse<PromotionValidationResponse>`) | Implemented |

### 2.23 Public Storefront CMS (`PublicStorefrontController`) — Public (`GET /api/v1/storefront/**`)

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/storefront/banners` | — | Active banners in schedule window -> `200 OK` (`SuccessResponse<List<BannerResponse>>`) | Implemented |
| `GET` | `/api/v1/storefront/settings` | — | Public store metadata, KHR rate, shipping policy (`standardShippingFee`, `freeShippingThreshold`, `estimatedShipBusinessDays`), refund policy (`refundWindowDays`, `refundPolicySummary`), and payment method availability (`defaultPaymentMethod`, `availablePaymentMethods`) -> `200 OK` (`SuccessResponse<PublicStoreSettingsResponse>`) | Implemented |

### 2.24 Admin Home Banners (`AdminBannerController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/banners` | — | Ordered list -> `200 OK` (`SuccessResponse<List<BannerResponse>>`) | Implemented |
| `GET` | `/api/v1/admin/banners/{bannerId}` | `UUID` | `200 OK` (`SuccessResponse<BannerResponse>`) | Implemented |
| `POST` | `/api/v1/admin/banners` | — | JSON `BannerRequest` (`imageUrl`) -> `201 Created` (`SuccessResponse<BannerResponse>`) | Implemented |
| `PUT` | `/api/v1/admin/banners/{bannerId}` | `UUID` | JSON `BannerRequest` (`imageUrl`) -> `200 OK` (`SuccessResponse<BannerResponse>`) | Implemented |
| `PATCH` | `/api/v1/admin/banners/{bannerId}/status` | `UUID` | Query param `isActive` -> `204 No Content` | Implemented |
| `PATCH` | `/api/v1/admin/banners/reorder` | — | `BannerReorderRequest` -> `204 No Content` | Implemented |
| `DELETE` | `/api/v1/admin/banners/{bannerId}` | `UUID` | `204 No Content` | Implemented |

### 2.25 Admin Store Settings (`AdminStoreSettingsController`) — `ROLE_ADMIN` Only

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/admin/settings` | — | `200 OK` (`SuccessResponse<AdminStoreSettingsResponse>`) | Implemented |
| `PUT` | `/api/v1/admin/settings` | — | `UpdateStoreSettingsRequest` -> `200 OK` (`SuccessResponse<AdminStoreSettingsResponse>`) | Implemented |
| `PATCH` | `/api/v1/admin/settings/payment-methods` | — | `UpdatePaymentMethodsRequest` (`bakongKhqrEnabled`, `cashOnDeliveryEnabled`, `defaultPaymentMethod`) -> `200 OK` (`SuccessResponse<AdminStoreSettingsResponse>`) | Implemented |

### 2.26 Smart Recommendations (`RecommendationController`) — Optional Auth (Except `POST /views`)

All `GET` endpoints enforce active, non-deleted, in-stock product eligibility and reuse `ProductResponse` inside `SuccessResponse<RecommendationFeedResponse>`. `POST /api/v1/recommendations/views` requires an authenticated UUID principal; read and event endpoints work for both guests and authenticated users via `CurrentUserService.getOptionalUserId()`.

| Method | Path | ID Type | Request / Response | Status |
|---|---|---|---|---|
| `GET` | `/api/v1/recommendations/for-you` | — | `limit` (1–20, default `8`), optional `departmentId`, `recentProductIds` (CSV, max `10`), `excludeProductIds` (CSV, max `20`) -> `200 OK` (`SuccessResponse<RecommendationFeedResponse>`) | Implemented |
| `GET` | `/api/v1/recommendations/products/{productId}/similar` | `Integer` | `limit` (1–20, default `6`) -> `200 OK` (`SuccessResponse<RecommendationFeedResponse>`), `404` if missing/inactive/deleted | Implemented |
| `GET` | `/api/v1/recommendations/cart-cross-sell` | — | `limit` (1–20, default `6`), optional `seedProductIds` (CSV, max `20`) -> `200 OK` (`SuccessResponse<RecommendationFeedResponse>`) | Implemented |
| `POST` | `/api/v1/recommendations/views` | — | Authenticated `RecordProductViewRequest` (`productId`) -> `204 No Content` | Implemented |
| `POST` | `/api/v1/recommendations/events` | — | `RecommendationEventRequest` (`surface`, `eventType`, `productId`, optional `sourceProductId`, `strategy`, optional `position`, optional `sessionKey`) -> `202 Accepted` | Implemented |

---

## 3. Planned Endpoints (Not Yet Implemented)

Core commerce scope supports **Checkout -> Bakong KHQR or Cash on Delivery -> Customer Refund** (`V1`–`V1_11`). The modules below exist in base migrations but are deferred outside the core v1 scope:

| Module | Planned Paths / Scope | Target Backlog Issue | Status |
|---|---|---|---|
| **Courier & Delivery Tracking (Deferred)** | `/api/v1/courier/**`, `/api/v1/orders/{orderId}/tracking`, `/api/v1/admin/couriers/**` | `ECOM-011` (#22) – `ECOM-013` (#24) (Descoped) | Planned |
| **API Keys & Webhooks (Deferred)** | `/api/v1/admin/api-keys/**`, `/api/v1/admin/webhooks/**` | `ECOM-015` (#26) (Descoped) | Planned |
