# [ECOM-001] Stabilize application configuration and environment profiles

- **Priority:** P0
- **Area:** Infrastructure
- **Milestone:** M1 — Foundation Stabilization
- **Dependencies:** None
- **Target integration branch:** `development`

## Objective

Make local, test, and Supabase-backed environments start predictably without accidentally requiring production credentials.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inspect `backend/src/main/resources/application.properties` and all profile-specific property files.
- Verify whether Supabase configuration is imported unconditionally.
- Separate local development, automated test, and Supabase environments using Spring profiles.
- Keep secrets in environment variables; provide safe example values in `.env.example` or documentation.
- Correct the observed `SUPABASE_SOTRAGE_URL` typo if it remains and standardize the variable name to `SUPABASE_URL`.
- Document required environment variables and startup commands.
- Verify Docker Compose service names, ports, health checks, and application connection settings.

## Acceptance criteria

- [ ] Default/local profile starts with documented local infrastructure and does not require Supabase secrets.
- [ ] Supabase profile loads Supabase-specific configuration only when selected.
- [ ] Test profile uses isolated configuration and never connects to production resources.
- [ ] No real credentials are committed.
- [ ] Environment variable names are consistent across properties, Compose, and docs.
- [ ] Startup instructions work from a clean checkout.

## Testing requirements

- Start the application using the documented local profile.
- Start using the Supabase profile with test credentials/project.
- Run application context tests under the test profile.
- Verify missing required variables fail with a clear configuration error.
- Verify the diff contains no secrets.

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

Do not change database schema in this issue unless configuration verification reveals a necessary, separately reviewed fix.
