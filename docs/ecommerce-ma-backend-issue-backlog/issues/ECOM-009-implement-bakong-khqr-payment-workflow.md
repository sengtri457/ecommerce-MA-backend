# [ECOM-009] Implement Bakong KHQR payment workflow

- **Priority:** P1
- **Area:** Payment
- **Milestone:** M3 — Payment
- **Dependencies:** ECOM-007, ECOM-008
- **Target integration branch:** `development`

## Objective

Create and verify a KHQR payment for an order and update payment/order state safely.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect existing payment tables, SQL functions, configuration, and any Bakong integration code.
- Define payment states, order/payment relationship, amount, currency, reference, QR payload, expiry, and provider transaction ID.
- Implement payment creation for an eligible pending order.
- Integrate with the approved Bakong API/library or documented provider interface behind a service/client abstraction.
- Verify payment through the authoritative provider mechanism; never trust a client callback or screenshot as proof.
- Verify amount, currency, merchant/account, order reference, and transaction uniqueness.
- Persist provider metadata safely with sensitive fields redacted.
- Implement idempotent confirmation and reconciliation.
- Define webhook signature/authentication if provider notifications are used.

## Acceptance criteria

- [ ] Payment can be created only for an eligible order.
- [ ] QR/payment reference is linked to one order and has clear expiry.
- [ ] Provider configuration is externalized.
- [ ] Payment is confirmed only after trusted provider verification.
- [ ] Amount and currency must match the order.
- [ ] Duplicate notifications or verification calls do not double-confirm.
- [ ] Failed/expired payments leave consistent order/payment state.
- [ ] Payment state changes are auditable.

## Testing requirements

- Mock provider responses in unit tests.
- Test success, pending, failed, expired, malformed, and timeout cases.
- Test amount/currency/reference mismatch.
- Test duplicate notification and replay behavior.
- Test untrusted client input cannot mark payment as paid.
- Add sandbox integration tests only when provider access is available.

## Out of scope

- Unrelated refactoring.
- Replacing the current architecture without an approved design decision.
- Direct changes to `main`, `production`, `staging`, or `development`.

## Agent completion checklist

- [ ] Inspected current implementation and documented what already exists.
- [ ] Confirmed dependencies and clarified unresolved design decisions.
- [ ] Implemented the issue scope.
- [ ] Added or updated automated tests.
- [ ] Ran compile and relevant tests; included exact commands/results in PR.
- [ ] Updated API/database documentation where required.
- [ ] Opened a PR targeting `development`.
- [ ] Added test evidence and known limitations to the issue.

## Notes / decisions

Do not invent provider endpoints or signing rules. Confirm the current official Bakong integration contract first.
