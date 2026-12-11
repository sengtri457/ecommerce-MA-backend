# [ECOM-004] Align API contract and implementation documentation

- **Priority:** P1
- **Area:** Documentation
- **Milestone:** M1 — Foundation Stabilization
- **Dependencies:** ECOM-001, ECOM-003
- **Target integration branch:** `development`

## Objective

Make API documentation reflect actual controllers, DTOs, validation, authorization, and database identifiers.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Compare `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md` with current controller mappings and DTOs.
- Compare older implementation journey/scaffolding documents with the current Maven project and implementation plan.
- Correct route mismatches, including catalog taxonomy routes where applicable.
- Correct product ID type documentation to match the actual API and persistence model.
- Document authentication, roles, pagination, validation, response wrappers, and error responses.
- Mark obsolete documents as historical or replace them with one current source of truth.
- Add request/response examples matching actual DTOs.

## Acceptance criteria

- [ ] Every documented implemented endpoint maps to a real controller method.
- [ ] HTTP method, path, ID type, request, response, and security requirements are accurate.
- [ ] Planned but unimplemented endpoints are clearly labelled planned.
- [ ] Framework/version and infrastructure docs match the current project.
- [ ] No contradictory active API route or identifier descriptions remain.

## Testing requirements

- Cross-check documented paths against controller annotations.
- Validate examples against DTO field names and types.
- Run available OpenAPI/documentation validation.
- Review links and startup instructions from a clean checkout.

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

Do not invent endpoints to make documentation look complete.
