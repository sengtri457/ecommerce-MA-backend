# [ECOM-010] Implement payment expiry and inventory release worker

- **Priority:** P1
- **Area:** Payment / Inventory
- **Milestone:** M3 — Payment
- **Dependencies:** ECOM-006, ECOM-009
- **Target integration branch:** `development`

## Objective

Expire unpaid orders safely and release inventory reservations without race conditions.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect whether `fn_release_expired_khqr_orders()` or equivalent database logic exists and determine whether it is active and correct.
- Choose one authoritative expiry mechanism: scheduled application worker, database job, or queue consumer.
- Query only eligible expired pending payments/orders.
- Transition payment/order/reservation states in a transaction.
- Release inventory exactly once.
- Make the worker safe across instances using row locking, claim/lease semantics, or database-backed coordination.
- Record outcomes and failures without logging secrets.
- Add retry/backoff for transient failures where appropriate.

## Acceptance criteria

- [ ] Expired unpaid orders transition according to documented rules.
- [ ] Inventory is released exactly once.
- [ ] Worker is safe when multiple instances run.
- [ ] Paid or cancelled orders are never expired.
- [ ] Worker crash does not leave reservations permanently locked without recovery.
- [ ] Processing is observable without sensitive data.
- [ ] Expiry duration is configurable and documented.

## Testing requirements

- Test expired and non-expired records.
- Test paid-order exclusion.
- Test duplicate/concurrent worker execution.
- Test failure and retry behavior.
- Test release idempotency.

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

Do not implement a second expiry mechanism if an existing database function already owns this responsibility.
