# Inventory Reservation & Concurrency Architecture (`ECOM-006`)

## 1. Authoritative Stock Model

- `product_variants.stock_quantity` (`CHECK (stock_quantity >= 0)`) is the **single authoritative available stock count** for both admin adjustments and customer checkout reservations.
- When a customer initiates checkout, `InventoryReservationService.reserveStock` atomically:
  1. Merges and sorts requested `variantId`s in ascending `UUID` order (`TreeMap`) so concurrent multi-item checkouts acquire row locks in identical order (deadlock-free).
  2. Acquires `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE`) on each `product_variants` row.
  3. Validates variant/product availability and `stock_quantity >= requestedQty`.
  4. Deducts `stock_quantity` and inserts `inventory_reservations` rows with `status = ACTIVE` and `expires_at` (default 15 minutes).

## 2. Reservation Lifecycle & State Machine

| State | Meaning | Stock Impact | Allowed Transitions |
|---|---|---|---|
| `ACTIVE` | Reserved for an in-flight checkout/payment window | Deducted from `product_variants.stock_quantity` | `CONSUMED`, `RELEASED`, `EXPIRED` |
| `CONSUMED` | Payment succeeded; stock permanently committed | Remains deducted | Terminal state (idempotent on repeat `consume`) |
| `RELEASED` | Checkout failed or order cancelled before payment | Restored to `product_variants.stock_quantity` once | Terminal state (idempotent on repeat `release`) |
| `EXPIRED` | Reservation TTL elapsed without payment (`expires_at < NOW()`) | Restored to `product_variants.stock_quantity` once | Terminal state |

## 3. Multi-Instance & Retry Safety

- **No in-memory locks:** Concurrency control relies on PostgreSQL row locks (`SELECT ... FOR UPDATE`), `CHECK (stock_quantity >= 0)`, and `UNIQUE (reservation_key, variant_id)`.
- **Idempotency:** Repeating `reserveStock` with the same `reservationKey`, repeating `consumeReservations` on an already `CONSUMED` key, or repeating `releaseReservations` on an already `RELEASED`/`EXPIRED` key is a safe no-op with zero double-deduction or double-restoration.
- **Admin separation:** `ProductServiceImpl.adjustStock` acquires the same `findByIdForUpdate` variant row lock directly for manual inventory adjustments without touching customer reservation records.
