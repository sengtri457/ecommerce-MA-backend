# [ECOM-012] Implement geospatial courier discovery

- **Priority:** P2
- **Area:** Delivery / PostGIS
- **Milestone:** M4 — Delivery and Operations
- **Dependencies:** ECOM-003, ECOM-011
- **Target integration branch:** `development`

## Objective

Use PostGIS to find available couriers near a delivery location using a documented distance and availability policy.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect PostGIS extensions, geography/geometry columns, indexes, and coordinate conventions.
- Define courier location update format, SRID, freshness window, and accuracy handling.
- Implement a repository query to find eligible couriers within a configurable radius.
- Use spatial indexes and parameterized queries.
- Exclude inactive, unavailable, unverified, stale-location, or already-assigned couriers as policy requires.
- Return distance in a documented unit.
- Do not expose private courier coordinates to customers unless explicitly allowed.

## Acceptance criteria

- [ ] Coordinates use consistent SRID and longitude/latitude order.
- [ ] Nearby query uses PostGIS spatial functions and an appropriate spatial index.
- [ ] Radius and location freshness are configurable.
- [ ] Ineligible couriers are excluded.
- [ ] Ordering is deterministic by distance and tie-breaker.
- [ ] Invalid coordinates are rejected.
- [ ] Location access is role-restricted.

## Testing requirements

- Test nearby, outside-radius, stale, unavailable, and invalid-coordinate cases.
- Verify query plan uses spatial index on representative data.
- Test distance unit and coordinate order.
- Test unauthorized access to courier location data.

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

Use a test database/container with PostGIS enabled.
