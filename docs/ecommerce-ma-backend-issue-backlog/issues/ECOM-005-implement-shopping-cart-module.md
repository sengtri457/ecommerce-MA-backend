# [ECOM-005] Implement shopping cart module

- **Priority:** P1
- **Area:** Cart
- **Milestone:** M2 — Commerce Core
- **Dependencies:** ECOM-002, ECOM-003
- **Target integration branch:** `development`

## Objective

Allow an authenticated customer to create and manage a persistent cart before checkout.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect product and variant models, stock fields, pricing rules, user identity, and response wrappers.
- Define whether cart lines reference product, variant, or both.
- Add cart and cart-item persistence using a Flyway migration if no suitable schema exists.
- Implement get-current-cart, add item, update quantity, remove item, and clear cart operations.
- Enforce product/variant availability and valid quantities.
- Prevent one user from reading or modifying another user's cart.
- Decide and document whether price is recalculated at checkout; cart display price is not authoritative.
- Use transactional updates for cart mutations.

## Acceptance criteria

- [ ] Each customer has an isolated active cart.
- [ ] Add, update, remove, clear, and retrieve operations work.
- [ ] Duplicate additions follow a documented merge/separate-line policy.
- [ ] Invalid quantities and unavailable products are rejected.
- [ ] Ownership is enforced on every cart operation.
- [ ] Cart response provides display data without exposing persistence entities.
- [ ] Checkout recalculates authoritative prices and availability.

## Testing requirements

- Test normal cart lifecycle and duplicate-line behavior.
- Test invalid quantity, deleted/inactive product, and invalid variant.
- Test cross-user access is denied.
- Test concurrent updates do not corrupt quantities.
- Test transaction rollback on partial failure.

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

Keep cart logic separate from order placement. A cart is mutable; an order is a stable purchase snapshot.
