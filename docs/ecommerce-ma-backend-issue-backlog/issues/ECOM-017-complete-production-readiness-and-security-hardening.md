# [ECOM-017] Complete production readiness and security hardening

- **Priority:** P1
- **Area:** Security / Operations
- **Milestone:** M5 — Release Readiness
- **Dependencies:** ECOM-001 through ECOM-016
- **Target integration branch:** `development`

## Objective

Prepare the backend for controlled production deployment with secure configuration, observability, and operational recovery.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Review authentication, authorization, CORS, CSRF assumptions, rate limits, request size limits, and secret handling.
- Review upload validation, file size limits, storage permissions, and deletion behavior.
- Add health/readiness checks distinguishing application availability from dependency readiness.
- Define structured logs with correlation/request IDs and sensitive-data redaction.
- Add metrics for API errors, latency, payment processing, order transitions, and background jobs.
- Document backup/restore, migration, deployment, rollback, and incident procedures.
- Verify production profile cannot start with insecure defaults.
- Review dependency vulnerabilities and supported Java/Spring versions.

## Acceptance criteria

- [ ] Production secrets are injected securely and never committed.
- [ ] Authorization covers every sensitive operation.
- [ ] Rate limits and request/file size limits are defined for exposed endpoints.
- [ ] Health/readiness checks behave correctly.
- [ ] Logs provide useful context without tokens or payment secrets.
- [ ] Critical jobs and payment failures are observable.
- [ ] Backup/restore and deployment procedures are documented and rehearsed where possible.
- [ ] Dependency/security scan results are reviewed.
- [ ] A release checklist exists and has an owner.

## Testing requirements

- Run full tests and production-profile context test.
- Test unauthorized access and common abuse cases.
- Verify health/readiness when dependencies are unavailable.
- Verify log redaction.
- Run available dependency/security scans.
- Perform a deployment rehearsal in a non-production environment.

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

Production readiness is not equivalent to deploying the application. Require operational evidence and a rollback plan.
