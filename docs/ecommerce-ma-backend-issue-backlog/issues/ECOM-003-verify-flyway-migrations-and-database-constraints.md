# [ECOM-003] Verify Flyway migrations and database constraints

- **Priority:** P0
- **Area:** Database
- **Milestone:** M1 — Foundation Stabilization
- **Dependencies:** ECOM-001
- **Target integration branch:** `development`

## Objective

Establish a repeatable, verified database baseline for local development, tests, and deployment.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inventory all Flyway migrations and determine the actual schema produced in order.
- Verify the reviewed migration sequence, including initial schema and subsequent audit/security migrations.
- Confirm tables, foreign keys, unique/check constraints, indexes, status representations, and PostGIS objects.
- Compare schema against current JPA entities and API contracts.
- Identify duplicate, missing, nullable, or conflicting definitions.
- Add new migrations for corrections. Do not edit migrations already applied in shared environments.
- Document database extensions and required privileges.

## Acceptance criteria

- [ ] All migrations apply to a clean PostgreSQL database.
- [ ] A second startup does not rerun or fail existing migrations.
- [ ] Required PostGIS extension and objects are present.
- [ ] Entity/schema mismatches are documented and corrected where in scope.
- [ ] Critical business invariants have database constraints where appropriate.
- [ ] Migration rollback limitations are documented where rollback is unsupported.

## Testing requirements

- Run Flyway against a clean disposable database.
- Run migration validation.
- Verify application context starts against the migrated database.
- Add migration tests or a reproducible verification script.
- Verify key foreign keys, indexes, and unique constraints with SQL.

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

Do not assume existing schema tables mean the corresponding Java services are implemented.
