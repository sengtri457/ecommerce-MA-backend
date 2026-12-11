# [ECOM-011] Implement courier profile and delivery assignment

- **Priority:** P2
- **Area:** Delivery
- **Milestone:** M4 — Delivery and Operations
- **Dependencies:** ECOM-008
- **Target integration branch:** `development`

## Objective

Represent couriers and assign eligible deliveries to an authorized courier.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect existing courier/delivery tables and role model.
- Define courier profile fields, verification/availability status, and relation to application user.
- Define delivery creation from eligible paid/ready orders.
- Implement admin/manual assignment first unless automatic dispatch is already specified.
- Enforce courier role and assignment ownership.
- Define delivery status transitions and assignment history.
- Prevent duplicate active assignments unless split delivery is explicitly supported.
- Define unassignment/reassignment rules and audit actor.

## Acceptance criteria

- [ ] Courier profile is linked to one application user.
- [ ] Only authorized admins/dispatchers can assign or reassign deliveries.
- [ ] Only eligible orders can become deliveries.
- [ ] Delivery has clear assigned courier and status.
- [ ] Assignment history is recorded.
- [ ] Couriers can view only deliveries assigned to them.
- [ ] Unauthorized users cannot alter assignment or delivery state.

## Testing requirements

- Test courier profile authorization.
- Test assignment and reassignment.
- Test duplicate assignment prevention.
- Test cross-courier access denial.
- Test delivery status transition validation.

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

Keep automatic nearest-courier selection for ECOM-012. This issue establishes the delivery domain first.
