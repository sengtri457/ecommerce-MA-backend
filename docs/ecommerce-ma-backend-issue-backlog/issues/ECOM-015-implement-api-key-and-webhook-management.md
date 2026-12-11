# [ECOM-015] Implement API key and webhook management

- **Priority:** P2
- **Area:** Integrations / Security
- **Milestone:** M4 — Delivery and Operations
- **Dependencies:** ECOM-008, ECOM-009
- **Target integration branch:** `development`

## Objective

Provide controlled webhook configuration and secure integration endpoints where required.

## Context

This issue comes from the repository review. Verify the latest `development` branch before implementation because some gaps may have changed since the review. Reuse existing project patterns and avoid duplicating functionality.

## Scope

- Inventory existing API key/webhook tables and database functions.
- Define concrete integration use cases before implementing generic key management.
- Store API key hashes, not plaintext keys. Show a generated secret only once.
- Define scopes, expiry, revocation, and rotation.
- Implement webhook registration and event subscription rules.
- Sign outbound payloads and include timestamp/replay protection.
- Implement delivery attempts, retry policy, dead-letter handling, and status.
- Validate inbound provider signatures.
- Add audit logging and rate limits.

## Acceptance criteria

- [ ] Plaintext API keys are not stored or logged.
- [ ] Keys can be scoped, revoked, expired, and rotated.
- [ ] Webhook subscriptions are restricted to authorized administrators.
- [ ] Outbound signatures can be verified by recipients.
- [ ] Retry behavior is bounded and observable.
- [ ] Replay attempts are rejected or safely deduplicated.
- [ ] Inbound authenticity is verified before state changes.
- [ ] Secrets are redacted from responses and logs.

## Testing requirements

- Test key hashing, authentication, scopes, expiry, and revocation.
- Test signature generation/verification.
- Test replay and duplicate delivery.
- Test retry/backoff and permanent failure.
- Test unauthorized management operations.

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

Do not expose a generic integration surface until concrete use cases and a threat model are agreed.
