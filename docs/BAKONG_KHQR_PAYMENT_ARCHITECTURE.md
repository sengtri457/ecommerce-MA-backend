# Bakong KHQR Payment Architecture (`ECOM-009`)

## 1. Payment State Machine (`payment_transactions`)

| Status | Meaning | Allowed Next States |
|---|---|---|
| `PENDING` | Dynamic EMVCo KHQR payload generated for a `PAYMENT_PENDING` order | `PAID`, `FAILED`, `EXPIRED` |
| `PAID` | Authoritatively verified via NBC Bakong Open API (`check_transaction_by_md5`) | *(terminal)* |
| `FAILED` | Provider returned `FAILED` (`responseCode = 3`), order cancelled, or verification mismatch occurred | *(admin reconcile may ask Bakong again, also after the order is `CANCELLED`)* |
| `EXPIRED` | Payment window elapsed and Bakong reported no payment | *(admin reconcile may ask Bakong again, also after the order is `CANCELLED`)* |

Every state transition writes an immutable audit entry in `payment_status_history` recording `from_status`, `to_status`, `source` (`INITIATE`, `CUSTOMER_VERIFY`, `ADMIN_RECONCILE`, `EXPIRY_WORKER`, `SWITCHED_TO_COD`, `SWITCHED_TO_COD_CHECK`), `note`, and `changed_at`.

When a payment is confirmed after its order was `CANCELLED`, the payment becomes `PAID` but the order stays `CANCELLED`, because its stock is already back on sale. The history note says to refund the customer manually.

## 2. Dynamic EMVCo KHQR Generation (`EmvKhqrPayloadGenerator`)

- Generates dynamic EMVCo KHQR TLV payloads (`Tag 01 = 12`) supporting `INDIVIDUAL` (`Tag 29`) and `MERCHANT` (`Tag 30`) Bakong accounts in `USD` (`840`) or `KHR` (`116`).
- Embeds merchant details, order `orderNumber` (`Tag 62` subtag `01`), creation/expiry timestamps (`Tag 99`), CRC-16/CCITT-FALSE (`Tag 63`), and the 32-char lowercase hex MD5 hash used for Bakong ledger lookup.
- Aligns QR expiry with the order's `khqrExpiresAt` / inventory reservation TTL. Partial unique index `uq_payment_tx_active_pending_order` ensures at most one active `PENDING` payment per order.

## 3. Authoritative Provider Verification & Replay Protection

- **Server-side pull only:** NBC Bakong Open API verifies payments via `POST {bakong.api.base-url}/v1/check_transaction_by_md5` with `Authorization: Bearer ${BAKONG_API_TOKEN}`. Client-submitted payment proofs or test simulation shortcuts are never trusted.
- **Validation checks before marking `PAID`:**
  1. Non-blank `data.hash` (`provider_transaction_id`).
  2. Uniqueness check (`uq_payment_tx_provider_tx_id`) ensuring the same provider transaction cannot confirm a second order.
  3. `data.toAccountId` matches `merchant_account_id`.
  4. `data.currency` matches the payment currency.
  5. `data.amount` equals the exact order payable amount (`compareTo == 0`).
  6. `data.externalRef` is not compared: it is the paying bank's own reference (for example `100FT...`), and the MD5 already ties the payment to one order.
- Admin reconcile and the expiry worker ask about every KHQR generated for the order, not only the newest one.
- **Atomic order coordination:** Lock ordering is always `Order` (`findByIdForUpdate`) -> `PaymentTransaction` (`findByOrderIdForUpdate`). On valid confirmation, `BakongPaymentServiceImpl` marks the payment `PAID` and invokes `OrderService.markOrderPaid` in the same transaction, consuming active `inventory_reservations` and transitioning the order to `PAID`.
- **Metadata redaction:** `PaymentMetadataRedactor` masks `fromAccountId` (e.g., `da***@aclb`) and excludes bearer tokens and raw HTTP headers from `redacted_provider_metadata` and exception messages.
- **Response envelope & transient retry handling:** `HttpBakongApiClient` parses both `responseCode` (`0` = success, `1` = fail) and `errorCode` (`1` = not found, `3` = failed, `6` = unauthorized, `9` = cannot connect, `17` = rate limited, `20` = service unavailable), handles floating-point timestamps (`createdDateMs` / `acknowledgedDateMs`), retries transient HTTP `429`/`502`/`503`/`504` responses with bounded backoff (`bakong.api.max-retries`, `bakong.api.retry-backoff-ms`), logs sanitized upstream `errorCode`/message without exposing tokens, and forwards a bounded `Retry-After` header on `503 PAYMENT_PROVIDER_ERROR` responses.

## 4. Configuration (`BakongProperties`)

| Variable | Property | Default | Description |
|---|---|---|---|
| `BAKONG_API_BASE_URL` | `bakong.api.base-url` | `https://api-bakong.nbc.gov.kh` | NBC Bakong Open API base URL |
| `BAKONG_API_TOKEN` | `bakong.api.token` | *(empty)* | Bearer token for authoritative MD5 checks |
| `BAKONG_API_USER_AGENT` | `bakong.api.user-agent` | `Mozilla/5.0 (compatible; MA-Ecommerce-Backend/1.0)` | Optional HTTP `User-Agent` header for Bakong requests |
| `BAKONG_API_MAX_RETRIES` | `bakong.api.max-retries` | `1` | Bounded retry count for transient HTTP `429`/`502`/`503`/`504` responses |
| `BAKONG_API_RETRY_BACKOFF_MS` | `bakong.api.retry-backoff-ms` | `500` | Base retry backoff in milliseconds (capped at 2000 ms per sleep) |
| `BAKONG_MERCHANT_ACCOUNT_ID` | `bakong.khqr.merchant-account-id` | `ma_atelier@bkrt` | Merchant Bakong account ID |
| `BAKONG_ACCOUNT_TYPE` | `bakong.khqr.account-type` | `INDIVIDUAL` | `INDIVIDUAL` (Tag 29) or `MERCHANT` (Tag 30) |
| `BAKONG_MERCHANT_NAME` | `bakong.khqr.merchant-name` | `ClothesDev` | Merchant display name (Tag 59) |
| `BAKONG_MERCHANT_CITY` | `bakong.khqr.merchant-city` | `Phnom Penh` | Merchant city (Tag 60) |
| `BAKONG_MERCHANT_ID` | `bakong.khqr.merchant-id` | *(empty)* | Merchant ID for `MERCHANT` accounts |
| `BAKONG_ACQUIRING_BANK` | `bakong.khqr.acquiring-bank` | *(empty)* | Acquiring bank for `MERCHANT` accounts |
| `BAKONG_KHQR_EXPIRY_MINUTES` | `bakong.khqr.expiry-minutes` | `5` | Default QR validity window in minutes |
| `BAKONG_DEEP_LINK_BASE_URL` | `bakong.khqr.deep-link-base-url` | *(empty)* | Optional base URL for KHQR deep links. When empty, the backend asks Bakong for a link (`/v1/generate_deeplink_by_qr`, 3 s limit); without an answer `deepLink` is `null` |

## 5. Dual Payment Methods (`BAKONG_KHQR` + `CASH_ON_DELIVERY`) & Runtime Toggling

- **Database Support (`V1_11__payment_methods_and_cod.sql`):**
  - `store_settings` stores `bakong_khqr_enabled`, `cash_on_delivery_enabled`, and `default_payment_method` (enforcing at least one enabled method and a valid enabled default).
  - `payment_transactions` allows nullable KHQR-only columns (`merchant_account_id`, `khqr_payload`, `khqr_md5`, `expires_at`) when `provider = 'CASH_ON_DELIVERY'`, while keeping them mandatory for `provider = 'BAKONG_KHQR'` via `chk_payment_tx_khqr_fields_required`.
- **COD Payment Ledger Lifecycle:**
  - Checkout creates a `PENDING` row (`provider = 'CASH_ON_DELIVERY'`, `bill_number = order_number`, KHQR fields `NULL`) and logs `PaymentStatusHistory` with `source = 'COD_ORDER_PLACED'`.
  - Admin `deliver` settles the row to `PAID` (`provider_transaction_id = 'COD-' + order_number`, `verified_at = now`, `source = 'COD_DELIVERED'`).
  - Customer cancel (`PROCESSING`) or admin cancel (`PROCESSING` / `READY_FOR_PICKUP`) marks the pending COD payment `FAILED` (`CUSTOMER_CANCEL` / `ADMIN_CANCEL`) and restocks order items.
  - A customer who switches from KHQR to cash leaves a `FAILED` KHQR row. After that QR expires, `PaymentExpiryWorker` asks Bakong about it: unpaid becomes `EXPIRED`; paid becomes `PAID`, closes the cash row and changes the order back to `BAKONG_KHQR`. When Bakong cannot answer, the worker asks again on its next run. This needs `PAYMENT_EXPIRY_WORKER_ENABLED=true` (the default).
  - Refund completion after delivery transitions the `PAID` COD payment to `REFUNDED`.
- **Runtime Toggle Precedence:**
  1. **Environment Overrides (`PaymentMethodProperties`):** `APP_PAYMENT_BAKONG_ENABLED`, `APP_PAYMENT_COD_ENABLED`, `APP_PAYMENT_DEFAULT_METHOD` (blank by default so DB is authoritative). When set, env values override DB immediately.
  2. **Database Runtime Switch (zero restart):** `PATCH /api/v1/admin/settings/payment-methods` or `PUT /api/v1/admin/settings` (`store_settings`).
  - Both methods always appear in `availablePaymentMethods` with `enabled`, `isDefault`, and `unavailableReason` so clients can surface maintenance messages gracefully.
- **Operational Failover & Recovery:**
  - **Failover during Bakong outage:** `PATCH /api/v1/admin/settings/payment-methods` with `{"bakongKhqrEnabled": false, "cashOnDeliveryEnabled": true, "defaultPaymentMethod": "CASH_ON_DELIVERY"}`.
  - **Restore after Bakong recovers:** `PATCH /api/v1/admin/settings/payment-methods` with `{"bakongKhqrEnabled": true, "cashOnDeliveryEnabled": true, "defaultPaymentMethod": "BAKONG_KHQR"}`.
- **KHQR Guards:** `initiate`, `status`, `verify`, and admin `reconcile` reject `CASH_ON_DELIVERY` orders with `400 Bad Request`; `confirmPaidBeforeExpiry` safely returns `false`.
