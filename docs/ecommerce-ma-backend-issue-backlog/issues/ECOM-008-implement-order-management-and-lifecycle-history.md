# [ECOM-008] Implement order management and lifecycle history

- **Priority:** P1
- **Area:** Orders
- **Milestone:** M2 — Commerce Core
- **Dependencies:** ECOM-007
- **Target integration branch:** `development`

## Objective

Provide reliable customer/admin order retrieval and controlled order-state transitions.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Define order statuses and allowed transitions as a state machine.
- Implement customer order list/detail with ownership checks and pagination.
- Implement admin order list/detail and permitted status operations.
- Persist status history with actor, timestamp, previous/next status, and optional reason.
- Define cancellation rules and interaction with inventory/payment state.
- Reject invalid transitions.
- Keep purchase snapshot data immutable.
- Add filtering by status/date/order reference where required.

## Acceptance criteria

- [ ] Status values and transition rules are documented.
- [ ] Customers can access only their own orders.
- [ ] Admin access is role-protected.
- [ ] Every transition is validated by the service.
- [ ] Status history is recorded for each successful transition.
- [ ] Invalid transitions do not mutate the order.
- [ ] Cancellation coordinates with payment and inventory rules.
- [ ] List endpoints are paginated.

## Testing requirements

- Test allowed/disallowed transitions.
- Test customer cross-account access denial.
- Test admin authorization and status history.
- Test concurrent transition attempts.
- Test cancellation with active/consumed reservations.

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

Do not allow arbitrary status updates from a generic request body. Use explicit validated transition operations.
