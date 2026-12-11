# [ECOM-007] Implement checkout preview and order placement

- **Priority:** P1
- **Area:** Checkout
- **Milestone:** M2 — Commerce Core
- **Dependencies:** ECOM-005, ECOM-006
- **Target integration branch:** `development`

## Objective

Convert a customer's cart into a validated order with a stable price and delivery-address snapshot.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Define checkout request and response DTOs.
- Implement preview that recalculates product/variant price, quantity, discount/tax/shipping if supported, and total.
- Validate the selected address belongs to the customer and is usable.
- Snapshot recipient, address, product name/SKU/variant, unit price, and line totals into order records.
- Implement order placement as one transaction: validate cart, reserve inventory, create order/items, and record initial status.
- Define idempotency so client retries do not create duplicate orders.
- Clear or mark the cart after successful order creation according to policy.
- Never trust client-submitted prices or totals.

## Acceptance criteria

- [ ] Preview returns server-calculated totals.
- [ ] Address ownership is verified.
- [ ] Order and items preserve purchase-time snapshots.
- [ ] Order placement and stock reservation are atomic.
- [ ] Duplicate idempotency key does not create a second order.
- [ ] Invalid cart, unavailable stock, or invalid address prevents order creation.
- [ ] Successful placement returns stable order ID and next payment state.

## Testing requirements

- Test valid/invalid cart and address ownership.
- Test price changes between cart and checkout.
- Test duplicate request/idempotency key.
- Test rollback when reservation or item persistence fails.
- Test monetary calculations using BigDecimal and defined rounding.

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

Confirm policies for discounts, shipping, taxes, and currency. If undefined, keep the first version explicit and minimal.
