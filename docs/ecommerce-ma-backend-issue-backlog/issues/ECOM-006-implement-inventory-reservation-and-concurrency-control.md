# [ECOM-006] Implement inventory reservation and concurrency control

- **Priority:** P1
- **Area:** Inventory
- **Milestone:** M2 — Commerce Core
- **Dependencies:** ECOM-003, ECOM-005
- **Target integration branch:** `development`

## Objective

Prevent overselling by reserving stock safely during the checkout/payment window.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect current stock adjustment implementation and product/variant stock schema.
- Decide authoritative stock level and reservation representation.
- Implement an inventory reservation model or equivalent transactional mechanism with expiry.
- Reserve stock atomically when checkout/order placement begins.
- Prevent concurrent requests from reserving more stock than available.
- Define reservation states such as ACTIVE, CONSUMED, RELEASED, and EXPIRED.
- Add indexes for reservation lookup and expiry processing.
- Keep admin stock adjustments separate from customer reservations.

## Acceptance criteria

- [ ] Customer checkout cannot make stock negative.
- [ ] Concurrent reservations cannot oversell the same stock.
- [ ] Reservation has expiry timestamp and explicit state.
- [ ] Successful payment consumes reservation exactly once.
- [ ] Failed, cancelled, or expired payment releases reservation exactly once.
- [ ] Repeated requests do not double-reserve or double-release.
- [ ] Reservation behavior is documented for product and variant stock.

## Testing requirements

- Integration-test concurrent reservations against PostgreSQL.
- Test insufficient stock.
- Test consume/release idempotency.
- Test expiry boundaries and transaction rollback.
- Verify database constraints prevent invalid stock values.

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

Do not rely only on an in-memory lock. Correctness must hold across multiple application instances.
