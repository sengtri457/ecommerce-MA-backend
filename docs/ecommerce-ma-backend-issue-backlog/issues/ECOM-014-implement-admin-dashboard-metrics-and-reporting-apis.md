# [ECOM-014] Implement admin dashboard metrics and reporting APIs

- **Priority:** P2
- **Area:** Admin / Analytics
- **Milestone:** M4 — Delivery and Operations
- **Dependencies:** ECOM-008, ECOM-009
- **Target integration branch:** `development`

## Objective

Provide reliable backend metrics for operational and sales dashboards.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Agree on metric definitions: gross sales, paid orders, cancellations, average order value, top products, and order status counts.
- Define timezone and date-boundary behavior.
- Implement role-protected reporting endpoints.
- Use database aggregation rather than loading all records into application memory.
- Add indexes based on measured query patterns.
- Ensure only eligible paid orders contribute to revenue according to policy.
- Document metric formulas and filters.

## Acceptance criteria

- [ ] Every metric has an explicit formula and timezone policy.
- [ ] Only authorized admins can access analytics.
- [ ] Revenue excludes unpaid/failed/cancelled records according to policy.
- [ ] Date filters and aggregation behavior are documented.
- [ ] Queries perform acceptably on representative data.
- [ ] Empty datasets return valid zero/empty responses.

## Testing requirements

- Test formulas with known fixture data.
- Test timezone/date boundaries.
- Test role authorization.
- Test empty and large result sets.
- Inspect query plans for expensive aggregates.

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

Backend APIs only; do not add frontend dashboard components in this issue.
