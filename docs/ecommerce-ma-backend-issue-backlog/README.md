# E-Commerce MA Backend — Engineering Issue Backlog

**Repository:** `sengtri457/ecommerce-MA-backend`  
**Target integration branch:** `development`  
**Baseline review:** 2026-12-09  
**Estimated overall progress at review:** ~40% (engineering estimate, not CI or test-coverage data)

## Purpose

This package converts the repository review into an actionable GitHub Issues backlog. Each issue can be assigned to a developer or coding agent, implemented in a focused branch, reviewed through a pull request, and tracked in GitHub Projects.

This is a proposed backlog. It does not mean the GitHub Issues have already been created.

## Current baseline

The review found a meaningful foundation:

- Spring Boot backend and Docker-based infrastructure.
- PostgreSQL/PostGIS schema and Flyway migrations.
- Supabase JWT integration foundation.
- Address module.
- Catalog and product administration/public APIs.
- Supabase Storage integration for product images.
- Initial automated unit/controller tests.

The major missing customer workflow is:

`Authentication → Catalog → Cart → Checkout → Payment → Order → Courier Dispatch → Live Tracking`

The review did not find complete Java business implementations for cart, checkout, payments, orders, courier dispatch, live tracking, analytics, or webhooks.

## Issue index

| ID | Priority | Issue | Depends on |
|---|---|---|---|
| ECOM-001 | P0 | Stabilize configuration and environment profiles | None |
| ECOM-002 | P0 | Complete user provisioning and identity lifecycle | ECOM-001 |
| ECOM-003 | P0 | Verify Flyway migrations and database constraints | ECOM-001 |
| ECOM-004 | P1 | Align API contract and implementation documentation | ECOM-001, ECOM-003 |
| ECOM-005 | P1 | Implement shopping cart module | ECOM-002, ECOM-003 |
| ECOM-006 | P1 | Implement inventory reservation and concurrency control | ECOM-003, ECOM-005 |
| ECOM-007 | P1 | Implement checkout preview and order placement | ECOM-005, ECOM-006 |
| ECOM-008 | P1 | Implement order management and lifecycle history | ECOM-007 |
| ECOM-009 | P1 | Implement Bakong KHQR payment workflow | ECOM-007, ECOM-008 |
| ECOM-010 | P1 | Implement payment expiry and inventory release worker | ECOM-006, ECOM-009 |
| ECOM-011 | P2 | Implement courier profile and delivery assignment | ECOM-008 |
| ECOM-012 | P2 | Implement geospatial courier discovery | ECOM-003, ECOM-011 |
| ECOM-013 | P2 | Implement delivery tracking and realtime updates | ECOM-011, ECOM-012 |
| ECOM-014 | P2 | Implement admin dashboard metrics and reporting APIs | ECOM-008, ECOM-009 |
| ECOM-015 | P2 | Implement API key and webhook management | ECOM-008, ECOM-009 |
| ECOM-016 | P0 | Add end-to-end integration and regression test suite | ECOM-001 through ECOM-010 |
| ECOM-017 | P1 | Production readiness and security hardening | ECOM-001 through ECOM-016 |

## Suggested milestones

1. **M1 — Foundation Stabilization:** ECOM-001 to ECOM-004
2. **M2 — Commerce Core:** ECOM-005 to ECOM-008
3. **M3 — Payment:** ECOM-009 to ECOM-010
4. **M4 — Delivery and Operations:** ECOM-011 to ECOM-015
5. **M5 — Release Readiness:** ECOM-016 to ECOM-017

## Suggested GitHub Project fields

- **Status:** Backlog, Ready, In Progress, In Review, Blocked, Done
- **Priority:** P0, P1, P2, P3
- **Area:** Infrastructure, Identity, Database, Catalog, Cart, Inventory, Checkout, Orders, Payment, Delivery, Tracking, Admin, Integrations, Quality
- **Type:** Feature, Bug, Security, Documentation, Technical Debt
- **Assignee:** person or agent responsible
- **Milestone:** Foundation, Commerce Core, Payment, Delivery, Production

## How to use this package

1. Review each issue against the current `development` branch before implementation.
2. Create GitHub Issues from the Markdown files. Keep the `ECOM-XXX` identifier in each title.
3. Add labels and milestones using `PROJECT_BOARD_SETUP.md`.
4. Assign one issue to one agent at a time unless tasks are explicitly independent.
5. The agent creates a feature branch from the latest `origin/development`.
6. The agent runs relevant tests and reports exact commands and results.
7. Open a PR targeting `development`, not `main`.
8. Require review before merging.
9. Close the issue only after the PR is merged and acceptance criteria are met.

## Important implementation rules

- Do not rewrite working modules without a demonstrated reason.
- Inspect existing entities, DTOs, repositories, migrations, exception handling, and response wrappers before adding new patterns.
- Do not assume the database schema and Java implementation are perfectly aligned. Verify both.
- Do not mark work complete because code was generated. Tests and review are required.
- Do not put secrets in source control, logs, issue comments, or test fixtures.
- Prefer additive, backward-compatible migrations. Never edit an already-applied migration in a shared environment.
- Any API contract change must update documentation and tests in the same PR.

## Review caveat

This backlog is based on source inspection, not a fresh build or runtime verification. Before implementation, the first agent must verify the current branch head, compile the project, inspect existing tests, and confirm whether any listed gap has since been implemented.
