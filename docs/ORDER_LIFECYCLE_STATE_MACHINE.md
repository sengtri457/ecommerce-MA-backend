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
  - Customers may self-cancel only while in `PAYMENT_PENDING`.
  - Cancelling an order with `ACTIVE` inventory reservations releases stock back to `product_variants.stock_quantity`.
  - Cancelling a `PAID`+ order whose reservations are already `CONSUMED` leaves `CONSUMED` reservations untouched so paid-order restocking/refunds remain explicit.
