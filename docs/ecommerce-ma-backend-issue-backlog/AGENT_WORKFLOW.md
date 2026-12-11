# Agent Implementation Contract

This is the execution contract for every coding agent working in this repository.

## 1. Branch safety

- Base all work on the latest `origin/development`.
- Never commit directly to `main`, `production`, `staging`, or `development`.
- Create one focused branch per issue, for example:
  - `feat/ecom-005-shopping-cart`
  - `fix/ecom-001-config-profiles`
  - `test/ecom-016-integration-suite`
  - `docs/ecom-004-api-contract`
- Do not reuse another agent's branch unless explicitly instructed.
- Do not force-push shared branches.
- Do not merge your own PR unless the repository owner explicitly authorizes it.

## 2. Required workflow

1. Fetch and inspect the latest `development`.
2. Read the issue and relevant repository documentation.
3. Inspect existing code before changing anything.
4. Write a short implementation plan and identify affected files.
5. Confirm dependencies are complete. If not, report the blocker.
6. Implement the smallest complete change that satisfies the issue.
7. Add or update tests.
8. Run formatting, compile, and relevant tests.
9. Review the diff for unrelated changes, secrets, generated files, and accidental schema changes.
10. Commit with a focused message referencing the issue.
11. Push the feature branch and open a PR targeting `development`.
12. Report changed files, migration impact, API impact, test commands/results, and known limitations.

## 3. Repository inspection checklist

Inspect as relevant:

- `backend/pom.xml`
- `backend/src/main/java`
- `backend/src/main/resources`
- `backend/src/test/java`
- `backend/src/main/resources/db/migration`
- Docker Compose files
- Current README and latest implementation plan
- Existing response envelopes, exception handling, validation, security configuration, and pagination utilities

Do not invent package names or conventions. Follow the existing module layout after verifying it.

## 4. Backend conventions

- Keep controllers thin. Business rules belong in services.
- Use request and response DTOs. Do not expose persistence entities directly.
- Enforce ownership and role authorization on the server.
- Validate input at the API boundary and enforce critical invariants in the service/database layer.
- Use transactions for multi-step business operations.
- Use database constraints as a final integrity boundary.
- Use `BigDecimal` for money, never floating-point types.
- Use `Instant` or a documented timezone strategy for timestamps.
- Use UUIDs where the existing schema and API contract define UUID identifiers.
- Paginate collection endpoints that can grow.
- Keep error responses consistent with existing response wrappers.
- Never log access tokens, payment credentials, secrets, or unnecessary personal data.

## 5. Database migration rules

- Add a new Flyway migration for schema changes.
- Never edit an already-applied migration to fix a deployed database.
- Follow the existing Flyway naming convention.
- Add indexes for actual query patterns and foreign-key lookup paths.
- Add unique/check/foreign-key constraints for business invariants.
- Test migrations against an empty database and, where practical, a database containing the previous schema.
- Document PostGIS extension and database privilege requirements.

## 6. API contract rules

For every endpoint, document:

- HTTP method and path
- Authentication and required role
- Request schema and validation
- Success response and status code
- Error cases
- Ownership rules
- Pagination/filter/sort behavior
- Idempotency behavior for retryable operations

Do not silently change an existing route or identifier type. Document a migration path if a change is required.

## 7. Required PR report

Use this structure in every PR:

```markdown
## Related issue
Closes ECOM-XXX

## Summary
- ...

## Implementation details
- ...

## Database changes
- [ ] None
- [ ] New Flyway migration(s): ...

## API changes
- [ ] None
- [ ] Added/changed endpoints: ...

## Security and authorization
- ...

## Tests
- Command:
- Result:

## Manual verification
- ...

## Risks / follow-up
- ...
```

## 8. Definition of Done

- [ ] Acceptance criteria are satisfied.
- [ ] Tests cover normal, invalid, unauthorized, and relevant edge cases.
- [ ] Application compiles.
- [ ] Relevant automated tests pass.
- [ ] Database migrations are included and verified if schema changed.
- [ ] API documentation is updated if behavior changed.
- [ ] No secrets or unrelated changes are included.
- [ ] PR targets `development`.
- [ ] PR review comments are resolved.
- [ ] Issue is updated with test evidence and remaining limitations.
