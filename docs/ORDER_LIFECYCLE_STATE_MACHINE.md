# Order Lifecycle & State Machine (`ECOM-008`)

## 1. Canonical Order Statuses (`order_status_enum`)

`PAYMENT_PENDING`, `PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DISPATCHED`, `OUT_FOR_DELIVERY`, `DELIVERED`, `CANCELLED`, `REFUNDED`.

## 2. Allowed Transitions (`OrderStatusTransitionPolicy`)

| From Status | Allowed Next Statuses | Actor / Trigger |
|---|---|---|
| `PAYMENT_PENDING` | `PAID`, `CANCELLED` | Payment confirmation (`markOrderPaid`), Customer cancel, Admin cancel, Expiry worker |
| `PAID` | `PROCESSING`, `CANCELLED`, `REFUNDED` | Admin (`process`, `cancel`, `refund`) |
| `PROCESSING` | `READY_FOR_PICKUP`, `CANCELLED`, `REFUNDED` | Admin (`ready-for-pickup`, `cancel`, `refund`) |
| `READY_FOR_PICKUP` | `DISPATCHED`, `CANCELLED`, `REFUNDED` | Admin / Dispatch (`dispatch`, `cancel`, `refund`) |
| `DISPATCHED` | `OUT_FOR_DELIVERY` | Admin / Courier (`out-for-delivery`) |
| `OUT_FOR_DELIVERY` | `DELIVERED` | Admin / Courier (`deliver`) |
| `DELIVERED` | `REFUNDED` | Admin (`refund`) |
| `CANCELLED` | *(terminal)* | — |
| `REFUNDED` | *(terminal)* | — |

## 3. Rules & Invariants

- **No generic status patching:** Transitions occur only through validated action endpoints (`process`, `ready-for-pickup`, `dispatch`, `out-for-delivery`, `deliver`, `cancel`, `refund`). Invalid transitions throw `409 Conflict` without mutating the order or writing history.
- **Row-level locking:** Every transition acquires `OrderRepository.findByIdForUpdate(orderId)` (`SELECT ... FOR UPDATE`) before validating and applying the transition.
- **Immutable purchase snapshots:** Order pricing, recipient/address snapshots, and `order_items` snapshots are never altered after order creation.
- **Audit trail:** Every successful transition inserts an `order_status_history` row recording `from_status`, `to_status`, `changed_by`, `note`, and `changed_at`.
- **Cancellation & inventory coordination:**
  - Customers may self-cancel `BAKONG_KHQR` orders only while in `PAYMENT_PENDING`, and `CASH_ON_DELIVERY` orders only while in `PROCESSING` (before `READY_FOR_PICKUP`).
  - Cancelling a `BAKONG_KHQR` order with `ACTIVE` inventory reservations releases stock back to `product_variants.stock_quantity`.
  - Cancelling a `PAID`+ `BAKONG_KHQR` order whose reservations are already `CONSUMED` leaves `CONSUMED` reservations untouched so paid-order restocking/refunds remain explicit.
  - Cancelling an unshipped `CASH_ON_DELIVERY` order (`PROCESSING` / `READY_FOR_PICKUP`) atomically restocks `order_items` via sorted `ProductVariantRepository.findByIdForUpdate`, marks the pending COD payment `FAILED`, and releases any promo usage.

## 4. Payment-Method-Specific Rules (`BAKONG_KHQR` vs `CASH_ON_DELIVERY`)

| Stage | `BAKONG_KHQR` | `CASH_ON_DELIVERY` |
|---|---|---|
| Initial `Order.status` | `PAYMENT_PENDING` | `PROCESSING` |
| Inventory at checkout | `ACTIVE` hold (5m TTL); consumed on Bakong `PAID` | Reserved and immediately `CONSUMED` |
| `orders.khqr_expires_at` | `now + 5m` (swept by `PaymentExpiryWorker`) | `NULL` (never auto-expired) |
| Payment settlement | `POST /api/v1/payments/khqr/verify/{orderId}` -> `PAID` | Automatic on Admin `deliver` -> `PAID` (`COD-<orderNumber>`) |
| Customer self-cancel | `PAYMENT_PENDING` only | `PROCESSING` only (before `READY_FOR_PICKUP`) |
| Admin cancel (`PROCESSING` / `READY_FOR_PICKUP`) | Leaves consumed reservations untouched | Restocks variants, marks pending COD payment `FAILED`, releases promo |
| Refund eligibility | `PAID`, `PROCESSING`, `READY_FOR_PICKUP`, `DELIVERED` | `DELIVERED` only (7 days from `deliveredAt`) |
| Verified reviews | Eligible at `PAID` or `DELIVERED` | Eligible at `DELIVERED` only |
| Admin revenue analytics | Counted in `PAID..DELIVERED` | Counted at `DELIVERED` only |
