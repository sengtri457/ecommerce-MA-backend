# Bakong KHQR Payment Architecture (`ECOM-009`)

## 1. Payment State Machine (`payment_transactions`)

| Status | Meaning | Allowed Next States |
|---|---|---|
| `PENDING` | Dynamic EMVCo KHQR payload generated for a `PAYMENT_PENDING` order | `PAID`, `FAILED`, `EXPIRED` |
| `PAID` | Authoritatively verified via NBC Bakong Open API (`check_transaction_by_md5`) | *(terminal)* |
| `FAILED` | Provider returned `FAILED` (`responseCode = 3`), order cancelled, or verification mismatch occurred | *(admin reconcile may retry if order still `PAYMENT_PENDING`)* |
| `EXPIRED` | Payment window elapsed without confirmation | *(admin reconcile may verify if paid prior to cancellation)* |

Every state transition writes an immutable audit entry in `payment_status_history` recording `from_status`, `to_status`, `source` (`INITIATE`, `STATUS_CHECK`, `CUSTOMER_VERIFY`, `ADMIN_RECONCILE`), `note`, and `changed_at`.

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
  6. If `data.externalRef` is returned, it matches `bill_number` (`order.orderNumber`).
- **Atomic order coordination:** Lock ordering is always `Order` (`findByIdForUpdate`) -> `PaymentTransaction` (`findByOrderIdForUpdate`). On valid confirmation, `BakongPaymentServiceImpl` marks the payment `PAID` and invokes `OrderService.markOrderPaid` in the same transaction, consuming active `inventory_reservations` and transitioning the order to `PAID`.
- **Metadata redaction:** `PaymentMetadataRedactor` masks `fromAccountId` (e.g., `da***@aclb`) and excludes bearer tokens and raw HTTP headers from `redacted_provider_metadata` and exception messages.

## 4. Configuration (`BakongProperties`)

| Variable | Property | Default | Description |
|---|---|---|---|
| `BAKONG_API_BASE_URL` | `bakong.api.base-url` | `https://api-bakong.nbc.gov.kh` | NBC Bakong Open API base URL |
| `BAKONG_API_TOKEN` | `bakong.api.token` | *(empty)* | Bearer token for authoritative MD5 checks |
| `BAKONG_MERCHANT_ACCOUNT_ID` | `bakong.khqr.merchant-account-id` | `ma_atelier@bkrt` | Merchant Bakong account ID |
| `BAKONG_ACCOUNT_TYPE` | `bakong.khqr.account-type` | `INDIVIDUAL` | `INDIVIDUAL` (Tag 29) or `MERCHANT` (Tag 30) |
| `BAKONG_MERCHANT_NAME` | `bakong.khqr.merchant-name` | `MA Atelier` | Merchant display name (Tag 59) |
| `BAKONG_MERCHANT_CITY` | `bakong.khqr.merchant-city` | `Phnom Penh` | Merchant city (Tag 60) |
| `BAKONG_MERCHANT_ID` | `bakong.khqr.merchant-id` | *(empty)* | Merchant ID for `MERCHANT` accounts |
| `BAKONG_ACQUIRING_BANK` | `bakong.khqr.acquiring-bank` | *(empty)* | Acquiring bank for `MERCHANT` accounts |
| `BAKONG_KHQR_EXPIRY_MINUTES` | `bakong.khqr.expiry-minutes` | `15` | Default QR validity window in minutes |
| `BAKONG_DEEP_LINK_BASE_URL` | `bakong.khqr.deep-link-base-url` | *(empty)* | Optional base URL for KHQR deep links |
