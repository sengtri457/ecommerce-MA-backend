# [ECOM-016] Add end-to-end integration and regression test suite

- **Priority:** P0
- **Area:** Quality / Testing
- **Milestone:** M5 — Release Readiness
- **Dependencies:** ECOM-001 through ECOM-010
- **Target integration branch:** `development`

## Objective

Verify the customer purchase workflow across security, database, catalog, cart, inventory, checkout, orders, and payment.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Review existing test coverage and identify gaps between unit tests and full application behavior.
- Configure reproducible test infrastructure for PostgreSQL/PostGIS and Redis only where used.
- Build integration tests using the real Spring application context and isolated test database.
- Cover identity mapping, address ownership, catalog retrieval, cart operations, inventory reservation, checkout, order creation, and payment transitions.
- Mock external Supabase/Bakong calls at service boundaries.
- Add migration validation to the test workflow.
- Add CI commands/workflow steps if CI exists; inspect the repository before assuming a CI provider.

## Acceptance criteria

- [ ] Clean database migrations are verified in automated tests.
- [ ] Core purchase workflow is covered from API to persistence.
- [ ] Authorization and ownership rules are tested.
- [ ] Inventory concurrency and payment idempotency have regression tests.
- [ ] External providers are mocked in deterministic tests.
- [ ] Test suite runs using documented commands.
- [ ] Failures provide actionable diagnostics.

## Testing requirements

- Run all unit tests.
- Run integration tests against disposable services.
- Run a clean Maven build.
- Verify tests do not require production provider credentials.
- Record exact commands and results in the PR.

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

Do not weaken assertions merely to make the build pass.
