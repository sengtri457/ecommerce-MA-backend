# Payment Expiry & Inventory Release Worker (`ECOM-010`)

## 1. Single Authoritative Mechanism

- Spring Boot's scheduled worker (`PaymentExpiryWorker` -> `PaymentExpiryServiceImpl`) is the **single authoritative payment expiry mechanism**.
- Legacy PostgreSQL function `fn_release_expired_khqr_orders()` (from `V1_1`) is retired in `V1_7__retire_legacy_khqr_expiry_function.sql` because it bypassed `inventory_reservations`, `payment_transactions`, and deterministic UUID variant lock ordering, which would cause double stock restoration when combined with `V1_4`.

## 2. Transactional State Coordination

Each candidate order (`status = 'PAYMENT_PENDING'` and `khqr_expires_at < now - graceSeconds`) is processed inside its own short `PROPAGATION_REQUIRES_NEW` transaction (`TransactionTemplate`):

1. Lock `orders` row (`SELECT ... FOR UPDATE`). Re-verify `status == PAYMENT_PENDING` and `khqrExpiresAt < cutoff` under lock; skip immediately if already `PAID`, `CANCELLED`, or still within the grace window.
2. Lock `payment_transactions` rows (`findByOrderIdForUpdate`). Skip if any row is already `PAID`.
3. If the order has a payment, ask Bakong one last time about each of its QR codes (`BakongPaymentService.confirmPaidBeforeExpiry`):
   - **Paid:** the payment and order become `PAID` and the reservation is consumed, even though it is past its `expires_at`.
   - **Not found, failed or mismatched** (for example a wrong amount): the order expires as below.
   - **Bakong unavailable:** nothing changes; the order keeps its stock and is asked again on the next sweep, with no time limit. After 3 such failures the sweep stops asking, so an outage does not cost one timeout per order; orders are taken in random order so stuck ones cannot block the rest. An admin can still cancel a waiting order by hand.
   - **No Bakong token configured:** the order expires without asking (a warning is logged).
4. Transition `PENDING` rows to `EXPIRED` and append `payment_status_history` (`EXPIRY_WORKER`).
5. Invoke `OrderService.expireUnpaidOrder(orderId, reason)`:
   - Enforces `previous == OrderStatus.PAYMENT_PENDING`.
   - Calls `InventoryReservationService.expireByOrderId(orderId, reason)` to restore `product_variants.stock_quantity` in deterministic ascending UUID order (`ACTIVE -> EXPIRED`) exactly once.
   - Transitions `orders.status` to `CANCELLED` and appends `order_status_history`.
6. Sweep any standalone overdue `inventory_reservations` rows (`expireOverdueReservations()`).

## 3. Multi-Instance Safety, Crash Recovery & Retries

- **Multi-instance serialization:** Competing workers block cleanly on `orders` row locks (`findByIdForUpdate`); once the winning instance commits (`CANCELLED`), peers re-check status under lock and return `SKIPPED` with zero double-restock.
- **Crash recovery:** Per-order `REQUIRES_NEW` transactions automatically roll back incomplete work on process crash and keep overdue `PAYMENT_PENDING` rows eligible on the next poll sweep.
- **Transient retries:** `TransientDataAccessException` (lock timeouts / serialization failures) retries up to `app.payment.expiry.max-retries` with linear backoff (`retryBackoffMs * attempt`) without aborting remaining candidates in the batch.
- **PII & secret safety:** Sweep logs record only batch counts and order UUIDs — never customer contact details, bearer tokens, or raw QR payloads.

## 4. Configuration (`PaymentExpiryProperties`)

| Variable | Property | Default | Description |
|---|---|---|---|
| `PAYMENT_EXPIRY_WORKER_ENABLED` | `app.payment.expiry.enabled` | `true` | Enables/disables scheduling & worker bean (`false` in `test` profile) |
| `PAYMENT_EXPIRY_MINUTES` | `app.payment.expiry.ttl-minutes` | `5` | Authoritative checkout/QR/reservation TTL in minutes |
| `PAYMENT_EXPIRY_GRACE_SECONDS` | `app.payment.expiry.grace-seconds` | `30` | Grace buffer past `expires_at` before worker expires pending orders |
| `PAYMENT_EXPIRY_POLL_INTERVAL_MS` | `app.payment.expiry.poll-interval-ms` | `60000` | Fixed delay in ms between expiry sweeps |
| `PAYMENT_EXPIRY_BATCH_SIZE` | `app.payment.expiry.batch-size` | `50` | Maximum candidate orders fetched per sweep |
| `PAYMENT_EXPIRY_MAX_RETRIES` | `app.payment.expiry.max-retries` | `3` | Retry attempts on transient DB lock errors |
| `PAYMENT_EXPIRY_RETRY_BACKOFF_MS` | `app.payment.expiry.retry-backoff-ms` | `200` | Base retry backoff in ms |
