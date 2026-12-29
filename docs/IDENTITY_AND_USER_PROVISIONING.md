# Identity Lifecycle & User Provisioning

## 1. Identity Mapping (`auth.users.id` ↔ `public.users.id`)

- In the `supabase` profile (`app.security.mode=supabase-jwt`), Spring Security verifies the Supabase OAuth2 JWT (`sub` claim = Supabase `auth.users.id` UUID) via JWKS.
- `application-supabase.properties` configures both `jws-algorithms=${SUPABASE_JWS_ALGORITHMS:ES256}` and `audiences=${SUPABASE_JWT_AUDIENCES:authenticated}`. Both must remain **non-blank** in production: blank `SUPABASE_JWT_AUDIENCES` skips audience validation, and blank `SUPABASE_JWS_ALGORITHMS` falls back to `RS256` (rejecting Supabase `ES256` tokens).
- `SupabaseJwtAuthenticationConverter` delegates to `UserProvisioningService.resolveOrProvisionFromJwt(Jwt)`, which resolves the `public.users` row by `id = UUID.fromString(jwt.getSubject())`.
- `JwtAuthenticationToken.getName()` is always set to the canonical application `users.id` UUID string. Services obtain this UUID via `CurrentUserService.getUserId()`.

## 2. Provider Tracking (`V1_13__user_auth_providers.sql`)

`public.users` tracks authentication providers with backward-compatible `VARCHAR` columns (compatible with both PostgreSQL `ddl-auto=validate` and H2 `test` mode):

| Column | Type / Constraint | Description |
|---|---|---|
| `auth_provider` | `VARCHAR(30) NOT NULL DEFAULT 'EMAIL'`, `CHECK (auth_provider IN ('EMAIL', 'GOOGLE', 'OTHER'))`, indexed (`idx_users_auth_provider`) | Original signup provider (`AuthProvider` enum: `EMAIL`, `GOOGLE`, `OTHER`). **Immutable once set** on returning users (only backfilled if `null`). |
| `linked_providers` | `VARCHAR(255) NOT NULL DEFAULT 'EMAIL'`, `CHECK (char_length(trim(linked_providers)) > 0)` | Sorted, deduplicated comma-separated canonical provider tokens (e.g., `EMAIL`, `GOOGLE`, `EMAIL,GOOGLE`). |

- **Primary provider derivation:** `app_metadata.provider`, falling back to the first non-blank entry of `app_metadata.providers` (no phantom `EMAIL` provider for Google-only signups).
- **Non-destructive `linked_providers` sync:** When `app_metadata.providers` is non-empty, `linked_providers` is replaced with the normalized set (always including `primary`). When `app_metadata.providers` is omitted and an explicit `provider` is present, `primary` is merged into the existing `linked_providers` instead of clobbering it.

## 3. Idempotent First-Login Provisioning & Returning-User Sync

When a valid Supabase JWT is presented for a `sub` UUID not yet in `public.users`:

1. The `email` claim is required and normalized (`trim().toLowerCase(Locale.ROOT)`).
2. A `User` record is created with server-controlled defaults:
   - `role = Role.ROLE_CUSTOMER`
   - `is_active = true`
   - `tier = "Member"`
   - `auth_provider` and `linked_providers` derived from `app_metadata`
3. Optional non-privileged profile fields are extracted from JWT claims / `user_metadata` and truncated to schema limits:
   - **Full name:** `full_name` -> `name` -> `given_name` + `family_name` (max 120 chars)
   - **Phone number:** `user_metadata.phone_number` -> `user_metadata.phone` -> top-level `phone` (max 30 chars)
   - **Avatar URL:** `avatar_url` -> `picture`, accepting only the first valid `https://` URL with a non-blank host, no userinfo (`user:pass@`), and length `<= 2048` (unsafe schemes such as `http:`, `javascript:`, or `data:` are silently ignored).
4. **Isolated per-repository-call transactions:** `UserProvisioningServiceImpl.resolveOrProvisionFromJwt` intentionally omits an outer `@Transactional` wrapper so each repository call runs in its own transaction. Concurrent first-login requests racing on `saveAndFlush` catch `DataIntegrityViolationException` after a clean rollback (avoiding PostgreSQL `SQLState 25P02` / `UnexpectedRollbackException`) and re-read the winning `users` row. Unresolved conflicts throw `BadCredentialsException` (`401 Account identity conflict`).

On returning logins:
- **Zero-write steady state:** No DB write is issued unless `auth_provider` was `null`, `linked_providers` changed, or a currently blank profile field is backfilled.
- **Non-destructive backfill:** Existing customer-edited `fullName`, `phoneNumber`, or `avatarUrl` values are never overwritten by OAuth claims.

## 4. Security & Privilege Guardrails

- **Client metadata is never trusted for authorization:** `user_metadata` and `app_metadata` cannot set or override `role`, `is_active`, or `tier`. Authorities are loaded exclusively from `public.users.role` in PostgreSQL.
- **Google email verification (defense-in-depth):** If the JWT includes Google (`auth_provider == GOOGLE` or `GOOGLE` in `linked_providers`) and `user_metadata.email_verified` is present with any value other than boolean `true` or case-insensitive `"true"`, authentication is rejected (`401 Unauthorized`). Because `user_metadata` is client-editable in Supabase, **authoritative Google email verification must also be enforced in Supabase Auth provider settings**.
- **Inactive or deleted identities:** If `users.is_active` is `false`, `SupabaseJwtAuthenticationConverter` throws `DisabledException` (returning `401 Unauthorized` via `AuthenticationEntryPointHandler`).
- **Invalid/malformed identities:** Missing or non-UUID `sub` claims or missing `email` on first login throw `BadCredentialsException` (`401 Unauthorized`). Non-UUID principals hitting `CurrentUserService.getUserId()` throw `UnauthorizedException` (`401 Unauthorized`).

## 5. Account Deletion & Google Re-Signup

- `DELETE /api/v1/users/me` deletes the Supabase Auth user (`supabaseAuthAdminClient.deleteUser(userId)`), clears personal data, replaces the email with `deleted-<userId>@deleted.invalid`, and marks the local `users` row inactive (`is_active = false`).
- Previously issued JWTs immediately fail with `401 Unauthorized`.
- Re-signing up later with the same Gmail creates a **new** Supabase `auth.users.id` UUID, which provisions a fresh active `public.users` row with `auth_provider = 'GOOGLE'` without colliding on the anonymized row's email.

## 6. User Profile & Controlled Admin Endpoints

| Method & Path | Role Required | Description |
|---|---|---|
| `GET /api/v1/users/me` | Authenticated (active) | Retrieve the current user's profile (`UserResponse`, including `authProvider` and `linkedProviders`) |
| `PUT /api/v1/users/me` | Authenticated (active) | Update `fullName`, `phoneNumber`, and `avatarUrl` only |
| `DELETE /api/v1/users/me` | Authenticated (active customer) | Delete the Supabase sign-in and personal data; the `users` row stays, inactive and anonymized |
| `GET /api/v1/admin/users` | `ROLE_ADMIN` | Paginated user list with optional `searchTerm`, `role`, `active`, and `authProvider` (`EMAIL`, `GOOGLE`, `OTHER`) filters (matching primary or linked providers) |
| `GET /api/v1/admin/users/{userId}` | `ROLE_ADMIN` | Inspect any user account |
| `PATCH /api/v1/admin/users/{userId}/role` | `ROLE_ADMIN` | Promote/change role (`ROLE_ADMIN`, `ROLE_STAFF`, `ROLE_COURIER`, `ROLE_CUSTOMER`); blocks admin self-demotion; logs `AUDIT user_role_changed` |
| `PATCH /api/v1/admin/users/{userId}/status` | `ROLE_ADMIN` | Activate/deactivate account; blocks admin self-deactivation; logs `AUDIT user_status_changed` |

## 7. Administrator Bootstrap & Local Test Provisioning

- **Bootstrapping the first `ROLE_ADMIN` (Supabase / Production):**
  1. Sign in once through Supabase Auth (Email or Google) so the user is provisioned with `ROLE_CUSTOMER` (or insert the matching `auth.users.id` UUID).
  2. Promote the user in PostgreSQL (never expose a public self-promotion endpoint):
     ```sql
     UPDATE public.users
     SET role = 'ROLE_ADMIN', is_active = TRUE, updated_at = NOW()
     WHERE email = 'admin@yourdomain.com';
     ```
- **Local Test Users (`dev-basic` mode):**
  - `DevUserConfig` registers in-memory Basic Auth identities (`admin`, `customer`, `staff`) when `app.security.mode=dev-basic`.
  - Endpoints that call `CurrentUserService.getUserId()` require a UUID principal (`JWT` subject UUID). Use `supabase-jwt` mode (or a mocked `JwtAuthenticationToken` in tests) when testing user-owned endpoints such as `/api/v1/users/me` and `/api/v1/address`.
- **Full Setup Runbook:** See [Google Account Login End-to-End Guide](GOOGLE_LOGIN_END_TO_END_GUIDE.md) for Google Cloud Console, Supabase Dashboard, Flutter mobile, and Web Admin Portal setup steps.
