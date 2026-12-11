# [ECOM-002] Complete user provisioning and identity lifecycle

- **Priority:** P0
- **Area:** Identity
- **Milestone:** M1 — Foundation Stabilization
- **Dependencies:** ECOM-001
- **Target integration branch:** `development`

## Objective

Ensure a valid Supabase-authenticated identity maps to exactly one active application user with a stable application UUID and role.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Trace Supabase login/JWT validation through the security filter chain, JWT converter, `CurrentUserService`, user entity, and repository.
- Define the source of truth for mapping Supabase Auth user ID to the application user.
- Implement or complete safe provisioning/synchronization for first login or registration.
- Define activation and deactivation rules. A client must not assign its own privileged role or active status.
- Ensure the principal name is the application user's UUID if `CurrentUserService` relies on `JwtAuthenticationToken.getName()`.
- Define behavior for deleted, inactive, unknown, or malformed identities.
- Document administrator promotion and test-user provisioning.

## Acceptance criteria

- [ ] A valid authenticated user maps to one application user.
- [ ] First-login provisioning is idempotent and creates no duplicates.
- [ ] Inactive users cannot access protected business endpoints.
- [ ] Client-controlled metadata cannot grant admin/courier roles.
- [ ] Unknown or invalid identities receive consistent 401/403 responses.
- [ ] Application user UUID is consistently used by ownership checks.
- [ ] Role changes are controlled and auditable.

## Testing requirements

- Unit-test JWT claim mapping and database lookup.
- Test first-login provisioning twice and assert one user exists.
- Test inactive, unknown, malformed, and revoked identities.
- Test role-escalation attempts through user-editable metadata.
- Test address ownership using the resolved application user UUID.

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

Coordinate with the existing Supabase project. Never store the Supabase service-role credential in the frontend.
