# Shopping Cart Module (`ECOM-005`)

## Purpose

Manages persistent per-customer shopping carts backed by `user_cart_items` (`V1__initial_schema.sql`). Each cart line references a `ProductVariant` (`variant_id`) and resolves parent `Product` details for display.

## Endpoints (`/api/v1/cart`)

All endpoints require an active authenticated user with a valid UUID principal (`CurrentUserService.getUserId()`). Ownership is strictly scoped to the authenticated customer (`user_id`).

| Method | Path | Description | Status Code |
|---|---|---|---|
| `GET` | `/api/v1/cart` | Retrieve current customer's cart | `200 OK` |
| `POST` | `/api/v1/cart/items` | Add item (`variantId`, `quantity`) using duplicate-line merge policy | `201 Created` |
| `PUT` | `/api/v1/cart/items/{cartItemId}` | Update `quantity` and/or `selected` flag | `200 OK` |
| `DELETE` | `/api/v1/cart/items/{cartItemId}` | Remove a line item | `200 OK` |
| `DELETE` | `/api/v1/cart` | Clear all items in the current customer's cart | `204 No Content` |

## Business Rules

- **Duplicate-line policy:** Adding a `variantId` that already exists in the customer's cart merges by summing quantities into the single `(user_id, variant_id)` row.
- **Concurrency & transaction safety:** Mutating operations are `@Transactional` and acquire `UserRepository.findByIdForUpdate(userId)` before mutating `user_cart_items`.
- **Availability & stock validation:**
  - Inactive or soft-deleted products/variants are rejected (`400 Bad Request`).
  - Missing variants or items not owned by the current customer return `404 Not Found`.
  - Merged or updated quantities exceeding `stock_quantity` return `409 Conflict`.
- **Display-only pricing:** `displayUnitPrice`, `lineTotal`, and `estimatedSubtotal` (`BigDecimal`) are indicative display values only. Authoritative prices, promotions, and inventory locking are calculated at checkout (`ECOM-006` / `ECOM-007`).
