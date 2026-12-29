# Identity Lifecycle & User Provisioning

## 1. Identity Mapping (`auth.users.id` ↔ `public.users.id`)

- In the `supabase` profile (`app.security.mode=supabase-jwt`), Spring Security verifies the Supabase OAuth2 JWT (`sub` claim = Supabase `auth.users.id` UUID) via JWKS.
- `SupabaseJwtAuthenticationConverter` delegates to `UserProvisioningService.resolveOrProvisionFromJwt(Jwt)`, which resolves the `public.users` row by `id = UUID.fromString(jwt.getSubject())`.
- `JwtAuthenticationToken.getName()` is always set to the canonical application `users.id` UUID string. Services obtain this UUID via `CurrentUserService.getUserId()`.

## 2. Idempotent First-Login Provisioning

When a valid Supabase JWT is presented for a `sub` UUID not yet in `public.users`:

1. The `email` claim is required and normalized (`trim().toLowerCase(Locale.ROOT)`).
2. A `User` record is created with server-controlled defaults:
   - `role = Role.ROLE_CUSTOMER`
   - `is_active = true`
   - `tier = "Member"`
3. Optional non-privileged profile fields (`full_name` / `name`, `phone_number` / `phone`, `avatar_url`) are read from `user_metadata` and truncated to schema limits.
4. Concurrent first-login requests racing on `saveAndFlush` catch `DataIntegrityViolationException` and re-read the winning `users` row so provisioning remains idempotent with zero duplicate records.

## 3. Security & Privilege Guardrails

- **Client metadata is never trusted for authorization:** `user_metadata` and `app_metadata` cannot set or override `role`, `is_active`, or `tier`. Authorities are loaded exclusively from `public.users.role` in PostgreSQL.
- **Inactive or deleted identities:** If `users.is_active` is `false`, `SupabaseJwtAuthenticationConverter` throws `DisabledException` (returning `401 Unauthorized` via `AuthenticationEntryPointHandler`).
- **Invalid/malformed identities:** Missing or non-UUID `sub` claims or missing `email` on first login throw `BadCredentialsException` (`401 Unauthorized`). Non-UUID principals hitting `CurrentUserService.getUserId()` throw `UnauthorizedException` (`401 Unauthorized`).

## 4. User Profile & Controlled Admin Endpoints

| Method & Path | Role Required | Description |
|---|---|---|
| `GET /api/v1/users/me` | Authenticated (active) | Retrieve the current user's profile (`UserResponse`) |
| `PUT /api/v1/users/me` | Authenticated (active) | Update `fullName`, `phoneNumber`, and `avatarUrl` only |
| `DELETE /api/v1/users/me` | Authenticated (active customer) | Delete the Supabase sign-in and personal data; the `users` row stays, inactive and without personal data |
| `GET /api/v1/admin/users/{userId}` | `ROLE_ADMIN` | Inspect any user account |
| `PATCH /api/v1/admin/users/{userId}/role` | `ROLE_ADMIN` | Promote/change role (`ROLE_ADMIN`, `ROLE_STAFF`, `ROLE_COURIER`, `ROLE_CUSTOMER`); blocks admin self-demotion; logs `AUDIT user_role_changed` |
| `PATCH /api/v1/admin/users/{userId}/status` | `ROLE_ADMIN` | Activate/deactivate account; blocks admin self-deactivation; logs `AUDIT user_status_changed` |

## 5. Administrator Bootstrap & Local Test Provisioning

- **Bootstrapping the first `ROLE_ADMIN` (Supabase / Production):**
  1. Sign in once through Supabase Auth so the user is provisioned with `ROLE_CUSTOMER` (or insert the matching `auth.users.id` UUID).
  2. Promote the user in PostgreSQL (never expose a public self-promotion endpoint):
     ```sql
     UPDATE public.users
     SET role = 'ROLE_ADMIN', is_active = TRUE, updated_at = NOW()
     WHERE email = 'admin@yourdomain.com';
     ```
- **Local Test Users (`dev-basic` mode):**
  - `DevUserConfig` registers in-memory Basic Auth identities (`admin`, `customer`, `staff`) when `app.security.mode=dev-basic`.
  - Endpoints that call `CurrentUserService.getUserId()` require a UUID principal (`JWT` subject UUID). Use `supabase-jwt` mode (or a mocked `JwtAuthenticationToken` in tests) when testing user-owned endpoints such as `/api/v1/users/me` and `/api/v1/address`.
