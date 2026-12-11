# [ECOM-013] Implement delivery tracking and realtime updates

- **Priority:** P2
- **Area:** Tracking / Realtime
- **Milestone:** M4 — Delivery and Operations
- **Dependencies:** ECOM-011, ECOM-012
- **Target integration branch:** `development`

## Objective

Allow authorized couriers to submit delivery location updates and customers/admins to view appropriate tracking state.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Define tracking event schema: delivery ID, courier ID, coordinates, accuracy, recorded time, received time, and source.
- Implement authenticated courier location update endpoint.
- Validate courier is assigned to the delivery.
- Store tracking history or a defined retention strategy and maintain latest known location.
- Publish realtime updates through approved Supabase Realtime or application event mechanism.
- Enforce customer ownership and admin access on tracking reads.
- Define throttling, stale-location behavior, and retention/privacy policy.
- Restrict location updates after delivery completion.

## Acceptance criteria

- [ ] Only assigned courier can submit updates.
- [ ] Invalid coordinates and malformed timestamps are rejected.
- [ ] Latest location and event history follow documented model.
- [ ] Customer can view tracking only for their own active order.
- [ ] Admin/dispatcher access is role-protected.
- [ ] Realtime messages contain only authorized, necessary fields.
- [ ] Tracking stops or is restricted after delivery completion.
- [ ] Retention and location privacy are documented.

## Testing requirements

- Test assigned/unassigned courier updates.
- Test customer ownership and admin access.
- Test invalid coordinates and stale updates.
- Test out-of-order event handling.
- Test realtime payload authorization and sensitive-data exclusion.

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

Confirm whether clients subscribe directly to Supabase Realtime or receive updates through a secured backend channel.
