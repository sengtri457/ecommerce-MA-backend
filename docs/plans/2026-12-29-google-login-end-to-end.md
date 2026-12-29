# Google Account Login (End-to-End) Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Integrate Google Account Sign-In end-to-end across Supabase Auth, the Spring Boot 4.1.2 OAuth2 Resource Server backend, PostgreSQL (`public.users`), Flutter mobile (`Ecormmerce_MA` Android/iOS), and the Web Admin Portal with provider tracking, Google OIDC provisioning hardening, JWT audience validation, and full automated test coverage.

**Architecture:** Retain the platform's Dual-Power Architecture where **Supabase Auth (GoTrue)** acts as the sole Identity Provider (Google OAuth/OIDC + Email/Password) and issues signed `ES256` JWTs (`aud: "authenticated"`, `sub: auth.users.id`), while **Spring Boot** acts as a stateless OAuth2 Resource Server. Add an additive Flyway migration (`V1_13__user_auth_providers.sql`) to track `auth_provider` (`EMAIL`, `GOOGLE`, `OTHER`) and canonical `linked_providers` (e.g. `EMAIL`, `GOOGLE`, `EMAIL,GOOGLE`) on `public.users`, harden `UserProvisioningServiceImpl` for Google OIDC claims (`picture`, `given_name`/`family_name`, HTTPS avatar validation, `email_verified` guard, non-destructive backfill, zero-write steady state), enforce `aud=authenticated` in `application-supabase.properties`, expose provider metadata in `UserResponse` and `GET /api/v1/admin/users?authProvider=...`, and ship complete Google Cloud Console, Supabase Dashboard, Flutter (`google_sign_in` + `signInWithIdToken`), and Web Admin (`signInWithOAuth` PKCE) integration runbooks.

**Tech Stack:** Java 21, Spring Boot 4.1.2, Spring Security OAuth2 Resource Server (ES256 JWKS), Spring Data JPA / Hibernate, MapStruct 1.6.3, PostgreSQL 16 + Flyway (`V1_13`), H2 (`test` profile), JUnit 5 + MockMvc, Supabase Auth, Flutter (`supabase_flutter` + `google_sign_in`), Web (`@supabase/supabase-js`).

---

## Confirmed Architectural Decisions

1. **Supabase Auth + Google Provider (No Custom Backend Token Minting):** Clients authenticate with Google through Supabase Auth (native `signInWithIdToken` on Flutter mobile; PKCE `signInWithOAuth` on Web) and send the standard Supabase Bearer JWT to Spring Boot. No passwords, refresh tokens, or duplicate `/api/v1/auth/google` exchange endpoints are added to Spring Boot; Supabase Storage, Realtime, RLS, and `DELETE /api/v1/users/me` continue working seamlessly.
2. **Database Provider Tracking (`V1_13__user_auth_providers.sql`):** Add `auth_provider VARCHAR(30) NOT NULL DEFAULT 'EMAIL'` (`EnumType.STRING`: `EMAIL`, `GOOGLE`, `OTHER`) and `linked_providers VARCHAR(255) NOT NULL DEFAULT 'EMAIL'` (sorted, deduplicated comma-separated canonical provider tokens) to `public.users`. Using `VARCHAR` works identically on PostgreSQL 16 (`ddl-auto=validate`) and H2 (`test` profile) without custom Hibernate array types, lets Flutter hide "Change Password" when `!linkedProviders.contains("EMAIL")`, and lets Admins filter `GET /api/v1/admin/users?authProvider=GOOGLE`.
3. **Strict Privilege & Data Safety Guardrails:**
   - Google login **always** provisions `Role.ROLE_CUSTOMER` (`is_active = true`, `tier = "Member"`). Admin/Staff/Courier roles remain exclusively server-managed in `public.users.role` and are never read from JWT `user_metadata` or `app_metadata`.
   - Returning-user sync performs **zero database writes** on steady-state requests (only writes when `linked_providers`/`auth_provider` changes or when backfilling a currently blank profile field), and **never overwrites** customer-edited `fullName`, `phoneNumber`, or `avatarUrl`.
   - OAuth avatar URLs (`avatar_url` / `picture`) must be valid `https://` URLs `<= 2048` characters; invalid schemes (`javascript:`, `http:`, `data:`) are silently dropped.
   - Google identities with explicit `user_metadata.email_verified = false` are rejected (`401 Unauthorized`).
   - `application-supabase.properties` enforces `spring.security.oauth2.resourceserver.jwt.audiences=${SUPABASE_JWT_AUDIENCES:authenticated}` via Spring Boot 4.1.2's native JWT audience validator.

---

## Git & Working Tree Prerequisites (Read Before Task 1)

- **Base branch:** `development` ONLY. Never checkout, pull from, push to, merge into, or open PRs targeting `main`.
- **Feature branch:** Create `feat/google-login-end-to-end` (or one branch per task) off latest `development` once any pre-existing uncommitted local changes are resolved/stashed by the developer (do **not** overwrite or commit unrelated local edits such as `application.properties`, `CorsConfigTest.java`, or untracked `AGENTS.md`).
- **Pre-existing local diff pitfall:** If `backend/src/main/resources/application.properties` has an uncommitted change (`BAKONG_MERCHANT_ACCOUNT_ID:ClothesDev@bkrt` instead of `ma_atelier@bkrt`), `ProfileConfigurationTest#bakongConfigurationIsExternalizedWithoutHardcodedSecrets` will fail until that unrelated change is reverted or aligned.
- **Commit attribution:** Every agent-created commit MUST include:
  ```text
  Co-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>
  ```
- **Windows PowerShell 5.1 note:** Run Maven commands from `backend/` using `.\mvnw.cmd`; separate commands with `;` (not `&&`).

---

## End-to-End Authentication Sequence

```mermaid
sequenceDiagram
    autonumber
    participant User as Shopper / Admin
    participant Client as Flutter App (Native) / Web Portal
    participant Google as Google OIDC
    participant Supa as Supabase Auth (GoTrue)
    participant API as Spring Boot Resource Server
    participant DB as PostgreSQL (public.users)

    alt Flutter Mobile (Android / iOS)
        User->>Client: Tap "Continue with Google"
        Client->>Google: Native GoogleSignIn (idToken + rawNonce)
        Google-->>Client: Google ID Token (verified email, name, picture)
        Client->>Supa: supabase.auth.signInWithIdToken(google, idToken, nonce)
    else Web Admin Portal
        User->>Client: Click "Continue with Google"
        Client->>Supa: supabase.auth.signInWithOAuth(google, PKCE)
        Supa->>Google: OAuth2 Authorization Code Flow
        Google-->>Supa: ID Token + Profile
        Supa-->>Client: Redirect /auth/callback?code=... -> Session
    end

    Supa-->>Client: Supabase ES256 JWT (sub=UUID, aud=authenticated, app_metadata.providers)
    Client->>API: GET /api/v1/users/me (Authorization: Bearer <JWT>)
    API->>API: Verify ES256 signature (JWKS), iss, exp, aud=authenticated
    API->>DB: Resolve/Provision public.users by id = sub
    Note over API,DB: First login: INSERT ROLE_CUSTOMER + auth_provider=GOOGLE + safe metadata.<br/>Linked login: sync linked_providers + backfill blank fields only.<br/>Steady state: 1 SELECT, 0 writes.
    API-->>Client: 200 OK UserResponse (role, authProvider, linkedProviders)
```

---

### Task 1: Add `AuthProvider` Enum and Provider Normalization Utilities

**Files:**
- Create: `backend/src/main/java/com/ma/backend/modules/user/enums/AuthProvider.java`
- Create: `backend/src/test/java/com/ma/backend/modules/user/enums/AuthProviderTest.java`

**Step 1: Write the failing test**

Create `backend/src/test/java/com/ma/backend/modules/user/enums/AuthProviderTest.java`:

```java
package com.ma.backend.modules.user.enums;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuthProviderTest {

    @Test
    void fromSupabaseClaimMapsKnownAndUnknownProvidersSafely() {
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim(null));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim("   "));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim("email"));
        assertEquals(AuthProvider.EMAIL, AuthProvider.fromSupabaseClaim(" EMAIL "));
        assertEquals(AuthProvider.GOOGLE, AuthProvider.fromSupabaseClaim("google"));
        assertEquals(AuthProvider.GOOGLE, AuthProvider.fromSupabaseClaim(" Google "));
        assertEquals(AuthProvider.OTHER, AuthProvider.fromSupabaseClaim("apple"));
        assertEquals(AuthProvider.OTHER, AuthProvider.fromSupabaseClaim("facebook"));
    }

    @Test
    void normalizeLinkedProvidersDeduplicatesSortsAndIncludesPrimary() {
        assertEquals(
                "GOOGLE",
                AuthProvider.normalizeLinkedProviders(AuthProvider.GOOGLE, List.of("google"))
        );
        assertEquals(
                "EMAIL,GOOGLE",
                AuthProvider.normalizeLinkedProviders(
                        AuthProvider.EMAIL,
                        Arrays.asList("google", "email", "GOOGLE", null, " ")
                )
        );
        assertEquals(
                "EMAIL,GOOGLE,OTHER",
                AuthProvider.normalizeLinkedProviders(
                        AuthProvider.GOOGLE,
                        List.of("apple", "email")
                )
        );
        assertEquals(
                "EMAIL",
                AuthProvider.normalizeLinkedProviders(null, null)
        );
    }

    @Test
    void parseLinkedProvidersReturnsSortedCanonicalListWithFallback() {
        assertEquals(
                List.of("EMAIL", "GOOGLE"),
                AuthProvider.parseLinkedProviders("GOOGLE, email , google", AuthProvider.EMAIL)
        );
        assertEquals(
                List.of("GOOGLE"),
                AuthProvider.parseLinkedProviders(null, AuthProvider.GOOGLE)
        );
        assertEquals(
                List.of("EMAIL"),
                AuthProvider.parseLinkedProviders("   ", null)
        );
    }
}
```

**Step 2: Run test to verify it fails**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=AuthProviderTest
```
Expected: FAIL with compilation error (`cannot find symbol: class AuthProvider`).

**Step 3: Write minimal implementation**

Create `backend/src/main/java/com/ma/backend/modules/user/enums/AuthProvider.java`:

```java
package com.ma.backend.modules.user.enums;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

public enum AuthProvider {
    EMAIL,
    GOOGLE,
    OTHER;

    public static AuthProvider fromSupabaseClaim(String rawProvider) {
        if (rawProvider == null || rawProvider.isBlank()) {
            return EMAIL;
        }
        return switch (rawProvider.trim().toLowerCase(Locale.ROOT)) {
            case "email" -> EMAIL;
            case "google" -> GOOGLE;
            default -> OTHER;
        };
    }

    public static String normalizeLinkedProviders(AuthProvider primary, Collection<?> rawProviders) {
        Set<String> normalized = new TreeSet<>();
        AuthProvider effectivePrimary = primary != null ? primary : EMAIL;
        normalized.add(effectivePrimary.name());

        if (rawProviders != null) {
            for (Object entry : rawProviders) {
                if (entry instanceof String value && !value.isBlank()) {
                    normalized.add(fromSupabaseClaim(value).name());
                }
            }
        }
        return String.join(",", normalized);
    }

    public static List<String> parseLinkedProviders(String storedProviders, AuthProvider fallback) {
        Set<String> parsed = new TreeSet<>();
        if (storedProviders != null && !storedProviders.isBlank()) {
            for (String token : storedProviders.split(",")) {
                if (!token.isBlank()) {
                    parsed.add(fromSupabaseClaim(token).name());
                }
            }
        }
        if (parsed.isEmpty()) {
            parsed.add((fallback != null ? fallback : EMAIL).name());
        }
        return List.copyOf(parsed);
    }
}
```

**Step 4: Run test to verify it passes**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=AuthProviderTest
```
Expected: PASS (`Tests run: 3, Failures: 0, Errors: 0`).

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/user/enums/AuthProvider.java backend/src/test/java/com/ma/backend/modules/user/enums/AuthProviderTest.java
git commit -m "feat(user): add AuthProvider enum and linked-provider normalization`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

### Task 2: Additive Flyway Migration `V1_13__user_auth_providers.sql`, `User` Entity, and H2 Test Schemas

**Files:**
- Create: `backend/src/main/resources/db/migration/V1_13__user_auth_providers.sql`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/entity/User.java`
- Modify: `backend/src/test/resources/sql/ecommerce-e2e-schema.sql`
- Modify: `backend/src/test/resources/sql/inventory-concurrency-schema.sql`
- Modify: `backend/src/test/resources/sql/payment-expiry-schema.sql`
- Modify: `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`
- Modify: `backend/src/test/java/com/ma/backend/db/PostgresFlywaySmokeTest.java`

**Step 1: Write the failing test**

In `backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java`:
1. In `migrationFilesFollowOrderedFlywayVersioning()`, add:
   ```java
   assertTrue(migrations.containsKey("V1_13__user_auth_providers.sql"));
   ```
2. Add a new test method right after `v112MigrationRenamesOnlyTheOldDefaultStoreName()`:
   ```java
   @Test
   void v113MigrationAddsUserAuthProviderColumnsConstraintsAndIndex() throws IOException {
       String v113 = loadMigrations().get("V1_13__user_auth_providers.sql");
       assertNotNull(v113);
       List<String> expectedTokens = List.of(
               "auth_provider",
               "linked_providers",
               "chk_users_auth_provider_valid",
               "chk_users_linked_providers_non_blank",
               "idx_users_auth_provider"
       );
       for (String token : expectedTokens) {
           assertTrue(v113.contains(token), "V1_13 missing expected token: " + token);
       }
   }
   ```

**Step 2: Run test to verify it fails**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=FlywayMigrationVerificationTest
```
Expected: FAIL because `V1_13__user_auth_providers.sql` does not exist yet.

**Step 3: Write migration, entity columns, and H2 test schema updates**

1. Create `backend/src/main/resources/db/migration/V1_13__user_auth_providers.sql`:
   ```sql
   -- Track primary auth provider and linked Supabase Auth providers on public.users.
   -- Existing rows default cleanly to EMAIL for zero-downtime backward compatibility.
   ALTER TABLE users
       ADD COLUMN IF NOT EXISTS auth_provider VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
       ADD COLUMN IF NOT EXISTS linked_providers VARCHAR(255) NOT NULL DEFAULT 'EMAIL';

   DO $$
   BEGIN
       IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_auth_provider_valid') THEN
           ALTER TABLE users
               ADD CONSTRAINT chk_users_auth_provider_valid
               CHECK (auth_provider IN ('EMAIL', 'GOOGLE', 'OTHER'));
       END IF;

       IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_linked_providers_non_blank') THEN
           ALTER TABLE users
               ADD CONSTRAINT chk_users_linked_providers_non_blank
               CHECK (char_length(trim(linked_providers)) > 0);
       END IF;
   END $$;

   CREATE INDEX IF NOT EXISTS idx_users_auth_provider ON users(auth_provider);
   ```

2. Modify `backend/src/main/java/com/ma/backend/modules/user/entity/User.java`:
   - Import `com.ma.backend.modules.user.enums.AuthProvider;`.
   - Add fields directly beneath `role`:
     ```java
     @Enumerated(EnumType.STRING)
     @Column(name = "auth_provider", length = 30, nullable = false)
     private AuthProvider authProvider = AuthProvider.EMAIL;

     @Column(name = "linked_providers", length = 255, nullable = false)
     private String linkedProviders = AuthProvider.EMAIL.name();
     ```

3. Modify the `CREATE TABLE users (...)` block in ALL THREE H2 test SQL schemas:
   - `backend/src/test/resources/sql/ecommerce-e2e-schema.sql`
   - `backend/src/test/resources/sql/inventory-concurrency-schema.sql`
   - `backend/src/test/resources/sql/payment-expiry-schema.sql`

   Add these two columns directly after `role VARCHAR(30) NOT NULL DEFAULT 'ROLE_CUSTOMER',`:
   ```sql
       auth_provider VARCHAR(30) NOT NULL DEFAULT 'EMAIL',
       linked_providers VARCHAR(255) NOT NULL DEFAULT 'EMAIL',
   ```

4. Modify `backend/src/test/java/com/ma/backend/db/PostgresFlywaySmokeTest.java`:
   Update line 55:
   ```java
   assertTrue(successCount >= 14, "Expected V1..V1_13 migrations applied, found " + successCount);
   ```

**Step 4: Run tests to verify they pass**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=FlywayMigrationVerificationTest,InventoryReservationConcurrencyTest,PaymentExpiryWorkerConcurrencyTest
```
Expected: PASS (`FlywayMigrationVerificationTest` validates `V1_13` tokens AND verifies `User.authProvider` / `User.linkedProviders` align with migrations).
If local Docker PostgreSQL is running, also run from repo root:
```powershell
.\backend\scripts\verify-flyway-migrations.ps1
```
Expected: Clean migration through `V1_13` + Hibernate `validate` pass.

**Step 5: Commit**

```powershell
git add backend/src/main/resources/db/migration/V1_13__user_auth_providers.sql backend/src/main/java/com/ma/backend/modules/user/entity/User.java backend/src/test/resources/sql/ecommerce-e2e-schema.sql backend/src/test/resources/sql/inventory-concurrency-schema.sql backend/src/test/resources/sql/payment-expiry-schema.sql backend/src/test/java/com/ma/backend/db/FlywayMigrationVerificationTest.java backend/src/test/java/com/ma/backend/db/PostgresFlywaySmokeTest.java
git commit -m "feat(user): add V1_13 migration and JPA fields for auth providers`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

### Task 3: Enforce Supabase JWT Audience (`authenticated`) and Configurable JWS Algorithms

**Files:**
- Modify: `backend/src/main/resources/application-supabase.properties:24-28`
- Modify: `backend/src/main/java/com/ma/backend/config/SupabaseProfileConfigValidator.java:46-56`
- Modify: `.env.example:13-19`
- Modify: `backend/src/test/java/com/ma/backend/config/ProfileConfigurationTest.java`

**Step 1: Write the failing test**

In `backend/src/test/java/com/ma/backend/config/ProfileConfigurationTest.java`, add:

```java
@Test
void supabasePropertiesEnforceAuthenticatedJwtAudienceAndConfigurableAlgorithms() throws IOException {
    ClassPathResource resource = new ClassPathResource("application-supabase.properties");
    Properties props = new Properties();
    try (var in = resource.getInputStream()) {
        props.load(in);
    }
    assertEquals(
            "${SUPABASE_JWS_ALGORITHMS:ES256}",
            props.getProperty("spring.security.oauth2.resourceserver.jwt.jws-algorithms")
    );
    assertEquals(
            "${SUPABASE_JWT_AUDIENCES:authenticated}",
            props.getProperty("spring.security.oauth2.resourceserver.jwt.audiences")
    );
}
```

**Step 2: Run test to verify it fails**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=ProfileConfigurationTest#supabasePropertiesEnforceAuthenticatedJwtAudienceAndConfigurableAlgorithms
```
Expected: FAIL (`jws-algorithms` is hardcoded `ES256` and `audiences` is `null`).

**Step 3: Write minimal implementation**

1. Modify `backend/src/main/resources/application-supabase.properties`:
   ```properties
   # Supabase OAuth2 JWT resource server
   app.security.mode=supabase-jwt
   spring.security.oauth2.resourceserver.jwt.jwk-set-uri=${SUPABASE_JWKS_URI:https://${SUPABASE_PROJECT_REF}.supabase.co/auth/v1/.well-known/jwks.json}
   spring.security.oauth2.resourceserver.jwt.issuer-uri=${SUPABASE_ISSUER_URI:https://${SUPABASE_PROJECT_REF}.supabase.co/auth/v1}
   spring.security.oauth2.resourceserver.jwt.jws-algorithms=${SUPABASE_JWS_ALGORITHMS:ES256}
   spring.security.oauth2.resourceserver.jwt.audiences=${SUPABASE_JWT_AUDIENCES:authenticated}
   ```

2. Modify `backend/src/main/java/com/ma/backend/config/SupabaseProfileConfigValidator.java`:
   Inside `validateRequiredProperties()`, alongside the `corsOrigins` and `bakong.api.token` warnings, add:
   ```java
   if (!StringUtils.hasText(environment.getProperty("spring.security.oauth2.resourceserver.jwt.audiences"))) {
       log.warn("spring.security.oauth2.resourceserver.jwt.audiences is blank; configure SUPABASE_JWT_AUDIENCES=authenticated to reject non-authenticated tokens.");
   }
   ```

3. Modify `.env.example` under `# Supabase project credentials`:
   ```env
   SUPABASE_JWS_ALGORITHMS=ES256
   SUPABASE_JWT_AUDIENCES=authenticated
   ```

**Step 4: Run test to verify it passes**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=ProfileConfigurationTest#supabasePropertiesEnforceAuthenticatedJwtAudienceAndConfigurableAlgorithms
```
Expected: PASS. (Run full `ProfileConfigurationTest` on a clean branch without the unrelated local `application.properties` diff.)

**Step 5: Commit**

```powershell
git add backend/src/main/resources/application-supabase.properties backend/src/main/java/com/ma/backend/config/SupabaseProfileConfigValidator.java .env.example backend/src/test/java/com/ma/backend/config/ProfileConfigurationTest.java
git commit -m "chore(security): enforce authenticated JWT audience in supabase profile`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

### Task 4: Harden `UserProvisioningServiceImpl` for Google OIDC Claims, Linked Accounts, and Zero-Write Steady State

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/user/service/impl/UserProvisioningServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/security/jwt/SupabaseJwtAuthenticationConverterTest.java`

**Step 1: Write the failing tests**

Add these test methods to `backend/src/test/java/com/ma/backend/security/jwt/SupabaseJwtAuthenticationConverterTest.java` (add imports for `AuthProvider`, `ArgumentCaptor`, `never`, and `assertNull`):

```java
@Test
@DisplayName("Should provision Google OAuth user with picture, given/family name fallback, and provider metadata")
void shouldProvisionGoogleUserWithPictureAndGivenFamilyNameFallback() {
    UUID userId = UUID.fromString("88888888-8888-8888-8888-888888888888");
    Jwt jwt = createJwt(Map.of(
            "sub", userId.toString(),
            "email", "Dara.Google@Gmail.com",
            "app_metadata", Map.of(
                    "provider", "google",
                    "providers", List.of("google")
            ),
            "user_metadata", Map.of(
                    "given_name", "Sok",
                    "family_name", "Dara",
                    "picture", "https://lh3.googleusercontent.com/a/profile-pic",
                    "email_verified", true
            )
    ));

    when(userRepository.findById(userId)).thenReturn(Optional.empty());
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    AbstractAuthenticationToken auth = converter.convert(jwt);
    assertEquals(userId.toString(), auth.getName());
    assertEquals(Set.of("ROLE_CUSTOMER"), authoritiesOf(auth));

    ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).saveAndFlush(captor.capture());
    User saved = captor.getValue();
    assertEquals("dara.google@gmail.com", saved.getEmail());
    assertEquals("Sok Dara", saved.getFullName());
    assertEquals("https://lh3.googleusercontent.com/a/profile-pic", saved.getAvatarUrl());
    assertEquals(AuthProvider.GOOGLE, saved.getAuthProvider());
    assertEquals("GOOGLE", saved.getLinkedProviders());
    assertEquals(Role.ROLE_CUSTOMER, saved.getRole());
    assertTrue(saved.isActive());
}

@Test
@DisplayName("Should reject Google OAuth token when email_verified is explicitly false")
void shouldRejectGoogleUserWithExplicitlyUnverifiedEmail() {
    UUID userId = UUID.fromString("88888888-8888-8888-8888-888888888889");
    Jwt jwt = createJwt(Map.of(
            "sub", userId.toString(),
            "email", "unverified@gmail.com",
            "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
            "user_metadata", Map.of("email_verified", false, "full_name", "Unverified User")
    ));

    assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
}

@Test
@DisplayName("Should drop non-HTTPS avatar URLs from OAuth metadata")
void shouldDropUnsafeAvatarUrlSchemesDuringProvisioning() {
    UUID userId = UUID.fromString("88888888-8888-8888-8888-88888888888a");
    Jwt jwt = createJwt(Map.of(
            "sub", userId.toString(),
            "email", "xss@gmail.com",
            "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
            "user_metadata", Map.of(
                    "full_name", "Safe Name",
                    "avatar_url", "javascript:alert(1)",
                    "picture", "http://insecure.example.com/pic.png"
            )
    ));

    when(userRepository.findById(userId)).thenReturn(Optional.empty());
    when(userRepository.saveAndFlush(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    converter.convert(jwt);

    ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
    verify(userRepository).saveAndFlush(captor.capture());
    assertNull(captor.getValue().getAvatarUrl());
}

@Test
@DisplayName("Should sync linked Google provider and backfill blank fields without overwriting user edits")
void shouldSyncLinkedGoogleProviderAndBackfillMissingFieldsWithoutOverwritingUserEdits() {
    UUID userId = UUID.fromString("99999999-9999-9999-9999-999999999999");
    User existing = new User();
    existing.setId(userId);
    existing.setEmail("linked@gmail.com");
    existing.setFullName("Customer Custom Name");
    existing.setAvatarUrl(null);
    existing.setAuthProvider(AuthProvider.EMAIL);
    existing.setLinkedProviders("EMAIL");
    existing.setRole(Role.ROLE_CUSTOMER);
    existing.setActive(true);

    Jwt jwt = createJwt(Map.of(
            "sub", userId.toString(),
            "email", "linked@gmail.com",
            "app_metadata", Map.of("provider", "email", "providers", List.of("email", "google")),
            "user_metadata", Map.of(
                    "full_name", "Google Profile Name",
                    "picture", "https://lh3.googleusercontent.com/a/linked-avatar",
                    "email_verified", true
            )
    ));

    when(userRepository.findById(userId)).thenReturn(Optional.of(existing));
    when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

    AbstractAuthenticationToken auth = converter.convert(jwt);
    assertEquals(userId.toString(), auth.getName());
    assertEquals("Customer Custom Name", existing.getFullName());
    assertEquals("https://lh3.googleusercontent.com/a/linked-avatar", existing.getAvatarUrl());
    assertEquals(AuthProvider.EMAIL, existing.getAuthProvider());
    assertEquals("EMAIL,GOOGLE", existing.getLinkedProviders());
    verify(userRepository, times(1)).save(existing);
}

@Test
@DisplayName("Should perform zero DB writes on steady-state returning Google user requests")
void shouldNotWriteToDatabaseOnSteadyStateReturningGoogleUser() {
    UUID userId = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    User existing = new User();
    existing.setId(userId);
    existing.setEmail("steady@gmail.com");
    existing.setFullName("Steady Shopper");
    existing.setAvatarUrl("https://lh3.googleusercontent.com/a/steady");
    existing.setAuthProvider(AuthProvider.GOOGLE);
    existing.setLinkedProviders("GOOGLE");
    existing.setRole(Role.ROLE_CUSTOMER);
    existing.setActive(true);

    Jwt jwt = createJwt(Map.of(
            "sub", userId.toString(),
            "email", "steady@gmail.com",
            "app_metadata", Map.of("provider", "google", "providers", List.of("google")),
            "user_metadata", Map.of(
                    "full_name", "Steady Shopper",
                    "picture", "https://lh3.googleusercontent.com/a/steady",
                    "email_verified", true
            )
    ));

    when(userRepository.findById(userId)).thenReturn(Optional.of(existing));

    AbstractAuthenticationToken auth = converter.convert(jwt);
    assertEquals(userId.toString(), auth.getName());
    verify(userRepository, never()).save(any(User.class));
    verify(userRepository, never()).saveAndFlush(any(User.class));
}

@Test
@DisplayName("Should reject email collision when another user UUID already owns the email")
void shouldRejectEmailCollisionAcrossDifferentSubjectUuids() {
    UUID newGoogleUserId = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");
    Jwt jwt = createJwt(Map.of(
            "sub", newGoogleUserId.toString(),
            "email", "taken@gmail.com",
            "app_metadata", Map.of("provider", "google", "providers", List.of("google"))
    ));

    when(userRepository.findById(newGoogleUserId)).thenReturn(Optional.empty(), Optional.empty());
    when(userRepository.saveAndFlush(any(User.class)))
            .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint users_email_key"));

    assertThrows(BadCredentialsException.class, () -> converter.convert(jwt));
}
```

**Step 2: Run test to verify new tests fail**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=SupabaseJwtAuthenticationConverterTest
```
Expected: FAIL on the 6 new Google OAuth / OIDC assertions.

**Step 3: Implement hardened `UserProvisioningServiceImpl`**

Replace `backend/src/main/java/com/ma/backend/modules/user/service/impl/UserProvisioningServiceImpl.java`:

```java
package com.ma.backend.modules.user.service.impl;

import com.ma.backend.modules.user.entity.User;
import com.ma.backend.modules.user.enums.AuthProvider;
import com.ma.backend.modules.user.enums.Role;
import com.ma.backend.modules.user.repository.UserRepository;
import com.ma.backend.modules.user.service.UserProvisioningService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserProvisioningServiceImpl implements UserProvisioningService {

    private static final int MAX_FULL_NAME_LENGTH = 120;
    private static final int MAX_PHONE_LENGTH = 30;
    private static final int MAX_AVATAR_URL_LENGTH = 2048;

    private final UserRepository userRepository;

    @Override
    @Transactional
    public User resolveOrProvisionFromJwt(Jwt jwt) {
        if (jwt == null || !StringUtils.hasText(jwt.getSubject())) {
            throw new BadCredentialsException("Invalid authentication subject");
        }

        UUID userId;
        try {
            userId = UUID.fromString(jwt.getSubject().trim());
        } catch (IllegalArgumentException ex) {
            throw new BadCredentialsException("Invalid authentication subject", ex);
        }

        ProviderClaims providerClaims = extractProviderClaims(jwt.getClaim("app_metadata"));
        Map<?, ?> userMetadata = asMap(jwt.getClaim("user_metadata"));
        verifyGoogleEmailIfApplicable(providerClaims, userMetadata);

        Optional<User> existingUser = userRepository.findById(userId);
        if (existingUser.isPresent()) {
            User activeUser = verifyActive(existingUser.get());
            return syncReturningUserIfChanged(activeUser, jwt, providerClaims, userMetadata);
        }

        String rawEmail = jwt.getClaimAsString("email");
        if (!StringUtils.hasText(rawEmail)) {
            throw new BadCredentialsException("Authenticated token is missing required email claim");
        }

        User newUser = new User();
        newUser.setId(userId);
        newUser.setEmail(rawEmail.trim().toLowerCase(Locale.ROOT));
        // Privilege fields are server-controlled; never read role, active status, or tier from JWT claims.
        newUser.setRole(Role.ROLE_CUSTOMER);
        newUser.setActive(true);
        newUser.setTier("Member");
        newUser.setAuthProvider(providerClaims.primary());
        newUser.setLinkedProviders(providerClaims.linkedProviders());
        applySafeProfileMetadata(newUser, jwt, userMetadata, true);

        try {
            User saved = userRepository.saveAndFlush(newUser);
            log.info(
                    "AUDIT user_provisioned userId={} authProvider={} linkedProviders={}",
                    saved.getId(),
                    saved.getAuthProvider(),
                    saved.getLinkedProviders()
            );
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // Concurrent first-login requests can race on the same Supabase user ID.
            Optional<User> racedUser = userRepository.findById(userId);
            if (racedUser.isPresent()) {
                return verifyActive(racedUser.get());
            }
            log.warn(
                    "Identity conflict provisioning userId={} authProvider={}: email already linked to another user record",
                    userId,
                    providerClaims.primary()
            );
            throw new BadCredentialsException("Account identity conflict", ex);
        }
    }

    private User verifyActive(User user) {
        if (!user.isActive()) {
            throw new DisabledException("User account is inactive");
        }
        return user;
    }

    private void verifyGoogleEmailIfApplicable(ProviderClaims providerClaims, Map<?, ?> userMetadata) {
        if (!providerClaims.includesGoogle() || userMetadata == null || !userMetadata.containsKey("email_verified")) {
            return;
        }
        Object verified = userMetadata.get("email_verified");
        boolean explicitlyUnverified = Boolean.FALSE.equals(verified)
                || (verified instanceof String str && "false".equalsIgnoreCase(str.trim()));
        if (explicitlyUnverified) {
            throw new BadCredentialsException("Google account email is not verified");
        }
    }

    private User syncReturningUserIfChanged(
            User user,
            Jwt jwt,
            ProviderClaims providerClaims,
            Map<?, ?> userMetadata
    ) {
        boolean dirty = false;

        if (providerClaims.hasExplicitProvider() && providerClaims.primary() != user.getAuthProvider()) {
            user.setAuthProvider(providerClaims.primary());
            dirty = true;
        }
        if (providerClaims.hasMetadata() && !providerClaims.linkedProviders().equals(user.getLinkedProviders())) {
            user.setLinkedProviders(providerClaims.linkedProviders());
            dirty = true;
        }
        if (applySafeProfileMetadata(user, jwt, userMetadata, false)) {
            dirty = true;
        }

        if (!dirty) {
            return user;
        }

        User saved = userRepository.save(user);
        log.info(
                "AUDIT user_identity_synced userId={} authProvider={} linkedProviders={}",
                saved.getId(),
                saved.getAuthProvider(),
                saved.getLinkedProviders()
        );
        return saved;
    }

    private boolean applySafeProfileMetadata(
            User user,
            Jwt jwt,
            Map<?, ?> metadata,
            boolean isNewUser
    ) {
        boolean changed = false;

        String fullName = extractFullName(metadata);
        if (fullName != null && (isNewUser || !StringUtils.hasText(user.getFullName()))) {
            user.setFullName(truncate(fullName, MAX_FULL_NAME_LENGTH));
            changed = true;
        }

        String phoneNumber = extractPhoneNumber(jwt, metadata);
        if (phoneNumber != null && (isNewUser || !StringUtils.hasText(user.getPhoneNumber()))) {
            user.setPhoneNumber(truncate(phoneNumber, MAX_PHONE_LENGTH));
            changed = true;
        }

        String avatarUrl = extractSafeAvatarUrl(metadata);
        if (avatarUrl != null && (isNewUser || !StringUtils.hasText(user.getAvatarUrl()))) {
            user.setAvatarUrl(avatarUrl);
            changed = true;
        }

        return changed;
    }

    private ProviderClaims extractProviderClaims(Object appMetadataClaim) {
        Map<?, ?> appMetadata = asMap(appMetadataClaim);
        if (appMetadata == null) {
            return new ProviderClaims(AuthProvider.EMAIL, AuthProvider.EMAIL.name(), false, false);
        }

        String rawProvider = asNonBlankString(appMetadata.get("provider"));
        Collection<?> rawProviders = (appMetadata.get("providers") instanceof Collection<?> c) ? c : null;

        boolean hasExplicitProvider = rawProvider != null;
        boolean hasProvidersList = rawProviders != null && !rawProviders.isEmpty();
        if (!hasExplicitProvider && !hasProvidersList) {
            return new ProviderClaims(AuthProvider.EMAIL, AuthProvider.EMAIL.name(), false, false);
        }

        AuthProvider primary = AuthProvider.fromSupabaseClaim(rawProvider);
        String linked = AuthProvider.normalizeLinkedProviders(primary, rawProviders);
        return new ProviderClaims(primary, linked, true, hasExplicitProvider);
    }

    private String extractFullName(Map<?, ?> metadata) {
        if (metadata == null) {
            return null;
        }
        String direct = firstNonBlankString(metadata, "full_name", "name");
        if (direct != null) {
            return direct;
        }
        String givenName = asNonBlankString(metadata.get("given_name"));
        String familyName = asNonBlankString(metadata.get("family_name"));
        if (givenName != null && familyName != null) {
            return givenName + " " + familyName;
        }
        return givenName != null ? givenName : familyName;
    }

    private String extractPhoneNumber(Jwt jwt, Map<?, ?> metadata) {
        String fromMetadata = metadata != null ? firstNonBlankString(metadata, "phone_number", "phone") : null;
        if (fromMetadata != null) {
            return fromMetadata;
        }
        return asNonBlankString(jwt.getClaimAsString("phone"));
    }

    private String extractSafeAvatarUrl(Map<?, ?> metadata) {
        if (metadata == null) {
            return null;
        }
        String candidate = firstNonBlankString(metadata, "avatar_url", "picture");
        return sanitizeHttpsUrl(candidate);
    }

    private String sanitizeHttpsUrl(String rawUrl) {
        if (!StringUtils.hasText(rawUrl)) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.length() > MAX_AVATAR_URL_LENGTH) {
            return null;
        }
        try {
            URI uri = URI.create(trimmed);
            if ("https".equalsIgnoreCase(uri.getScheme()) && StringUtils.hasText(uri.getHost())) {
                return trimmed;
            }
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        return null;
    }

    private Map<?, ?> asMap(Object claim) {
        return claim instanceof Map<?, ?> map ? map : null;
    }

    private String firstNonBlankString(Map<?, ?> metadata, String... keys) {
        for (String key : keys) {
            String value = asNonBlankString(metadata.get(key));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private String asNonBlankString(Object value) {
        return (value instanceof String str && StringUtils.hasText(str)) ? str.trim() : null;
    }

    private String truncate(String value, int maxLength) {
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record ProviderClaims(
            AuthProvider primary,
            String linkedProviders,
            boolean hasMetadata,
            boolean hasExplicitProvider
    ) {
        boolean includesGoogle() {
            return primary == AuthProvider.GOOGLE
                    || ("," + linkedProviders + ",").contains("," + AuthProvider.GOOGLE.name() + ",");
        }
    }
}
```

**Step 4: Run tests to verify all 14 tests pass**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=SupabaseJwtAuthenticationConverterTest
```
Expected: PASS (`Tests run: 14, Failures: 0, Errors: 0`).

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/user/service/impl/UserProvisioningServiceImpl.java backend/src/test/java/com/ma/backend/security/jwt/SupabaseJwtAuthenticationConverterTest.java
git commit -m "feat(security): harden Google OIDC user provisioning and linked-account sync`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

### Task 5: Expose `authProvider` & `linkedProviders` in `UserResponse`, `UserMapper`, and Admin User Filter

**Files:**
- Modify: `backend/src/main/java/com/ma/backend/modules/user/dto/response/UserResponse.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/mapper/UserMapper.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/dto/request/AdminUserFilterRequest.java`
- Modify: `backend/src/main/java/com/ma/backend/modules/user/service/impl/UserServiceImpl.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/user/service/impl/UserServiceImplTest.java`
- Modify: `backend/src/test/java/com/ma/backend/modules/user/controller/UserControllerTest.java`

**Step 1: Write the failing tests**

1. In `backend/src/test/java/com/ma/backend/modules/user/service/impl/UserServiceImplTest.java`, add:
   ```java
   @Test
   void getCurrentUserProfileExposesAuthProviderAndParsedLinkedProviders() {
       UUID userId = UUID.randomUUID();
       User user = createUser(userId, Role.ROLE_CUSTOMER, true);
       user.setAuthProvider(AuthProvider.GOOGLE);
       user.setLinkedProviders("EMAIL,GOOGLE");

       when(currentUserService.getUserId()).thenReturn(userId);
       when(userRepository.findById(userId)).thenReturn(Optional.of(user));
       when(orderRepository.countByCustomerId(userId)).thenReturn(0L);
       when(wishlistRepository.countActiveByUserId(userId)).thenReturn(0L);
       when(userAddressRepository.countByUserId(userId)).thenReturn(0);

       UserResponse response = userService.getCurrentUserProfile();
       assertEquals(AuthProvider.GOOGLE, response.getAuthProvider());
       assertEquals(List.of("EMAIL", "GOOGLE"), response.getLinkedProviders());
   }
   ```
2. In `backend/src/test/java/com/ma/backend/modules/user/controller/UserControllerTest.java`, add:
   ```java
   @Test
   void adminListUsersSupportsAuthProviderFilterAndReturnsProviderFields() throws Exception {
       UUID userId = UUID.randomUUID();
       UserResponse user = UserResponse.builder()
               .id(userId)
               .email("google.buyer@gmail.com")
               .role(Role.ROLE_CUSTOMER)
               .authProvider(AuthProvider.GOOGLE)
               .linkedProviders(List.of("GOOGLE"))
               .active(true)
               .build();

       when(userService.getAdminUsers(any(), any()))
               .thenReturn(new PageImpl<>(List.of(user), PageRequest.of(0, 20), 1));

       mockMvc.perform(get("/api/v1/admin/users").param("authProvider", "GOOGLE"))
               .andExpect(status().isOk())
               .andExpect(jsonPath("$.payload[0].authProvider").value("GOOGLE"))
               .andExpect(jsonPath("$.payload[0].linkedProviders[0]").value("GOOGLE"));
   }
   ```

**Step 2: Run tests to verify they fail**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=UserServiceImplTest,UserControllerTest
```
Expected: FAIL with compilation errors (`authProvider` / `linkedProviders` missing on `UserResponse`).

**Step 3: Implement DTO, MapStruct mapper, and Admin filter specification**

1. Modify `backend/src/main/java/com/ma/backend/modules/user/dto/response/UserResponse.java`:
   - Import `com.ma.backend.modules.user.enums.AuthProvider;` and `java.util.List;`.
   - Add directly below `role`:
     ```java
     private AuthProvider authProvider;
     private List<String> linkedProviders;
     ```

2. Modify `backend/src/main/java/com/ma/backend/modules/user/mapper/UserMapper.java`:
   ```java
   package com.ma.backend.modules.user.mapper;

   import com.ma.backend.modules.user.dto.response.UserResponse;
   import com.ma.backend.modules.user.entity.User;
   import com.ma.backend.modules.user.enums.AuthProvider;
   import org.mapstruct.Mapper;
   import org.mapstruct.Mapping;

   @Mapper(componentModel = "spring", imports = AuthProvider.class)
   public interface UserMapper {

       @Mapping(source = "active", target = "active")
       @Mapping(
               target = "linkedProviders",
               expression = "java(AuthProvider.parseLinkedProviders(user.getLinkedProviders(), user.getAuthProvider()))"
       )
       @Mapping(target = "ordersCount", ignore = true)
       @Mapping(target = "wishlistCount", ignore = true)
       @Mapping(target = "addressesCount", ignore = true)
       UserResponse toResponse(User user);
   }
   ```

3. Modify `backend/src/main/java/com/ma/backend/modules/user/dto/request/AdminUserFilterRequest.java`:
   ```java
   package com.ma.backend.modules.user.dto.request;

   import com.ma.backend.modules.user.enums.AuthProvider;
   import com.ma.backend.modules.user.enums.Role;
   import lombok.Data;

   @Data
   public class AdminUserFilterRequest {
       private String searchTerm;
       private Role role;
       private Boolean active;
       private AuthProvider authProvider;
   }
   ```

4. Modify `backend/src/main/java/com/ma/backend/modules/user/service/impl/UserServiceImpl.java`:
   Inside `getAdminUsers(AdminUserFilterRequest filter, Pageable pageable)` specification block (right after `if (filter.getActive() != null)`):
   ```java
   if (filter.getAuthProvider() != null) {
       String tokenPattern = "%," + filter.getAuthProvider().name() + ",%";
       predicates.add(cb.or(
               cb.equal(root.get("authProvider"), filter.getAuthProvider()),
               cb.like(cb.concat(cb.concat(",", root.<String>get("linkedProviders")), ","), tokenPattern)
       ));
   }
   ```

**Step 4: Run tests to verify they pass**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=UserServiceImplTest,UserControllerTest
```
Expected: PASS (`Failures: 0, Errors: 0`).

**Step 5: Commit**

```powershell
git add backend/src/main/java/com/ma/backend/modules/user/dto/response/UserResponse.java backend/src/main/java/com/ma/backend/modules/user/mapper/UserMapper.java backend/src/main/java/com/ma/backend/modules/user/dto/request/AdminUserFilterRequest.java backend/src/main/java/com/ma/backend/modules/user/service/impl/UserServiceImpl.java backend/src/test/java/com/ma/backend/modules/user/service/impl/UserServiceImplTest.java backend/src/test/java/com/ma/backend/modules/user/controller/UserControllerTest.java
git commit -m "feat(user): expose authProvider and linkedProviders in profile and admin user filter`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

### Task 6: End-to-End Integration Tests, API Contract Updates, and Full Google Cloud / Supabase / Flutter / Web Setup Runbook

**Files:**
- Modify: `backend/src/test/java/com/ma/backend/e2e/CustomerEcommerceJourneyIntegrationTest.java`
- Modify: `backend/src/test/java/com/ma/backend/e2e/StorefrontAndAdminJourneyIntegrationTest.java`
- Create: `docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md`
- Modify: `docs/IDENTITY_AND_USER_PROVISIONING.md`
- Modify: `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`
- Modify: `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`
- Modify: `ReadMe.md`

**Step 1: Write the E2E integration tests**

1. In `backend/src/test/java/com/ma/backend/e2e/CustomerEcommerceJourneyIntegrationTest.java`, add `googleOAuthProvisioningEditPreservationAndDeletionReSignupJourney()`:
   - Stub a Google Supabase JWT (`token-google-1`, `userId1`, `email = "lina.google@gmail.com"`, `app_metadata = {provider: "google", providers: ["google"]}`, `user_metadata = {full_name: "Lina Google", picture: "https://lh3.googleusercontent.com/a/lina", email_verified: true, role: "ROLE_ADMIN"}`).
   - `GET /api/v1/users/me` -> `200 OK`, assert `payload.authProvider == "GOOGLE"`, `payload.linkedProviders[0] == "GOOGLE"`, `payload.fullName == "Lina Google"`, `payload.avatarUrl == "https://lh3.googleusercontent.com/a/lina"`, `payload.role == "ROLE_CUSTOMER"`.
   - `GET /api/v1/admin/users` with same token -> `403 Forbidden` (privilege escalation blocked).
   - `PUT /api/v1/users/me` with `{"fullName": "Lina Edited"}` -> `200 OK`.
   - Follow-up `GET /api/v1/users/me` with same Google JWT -> assert `payload.fullName == "Lina Edited"` (user edit is preserved).
   - `DELETE /api/v1/users/me` -> `204 No Content`, verify `supabaseAuthAdminClient.deleteUser(userId1)` called, subsequent `GET /api/v1/users/me` with `token-google-1` -> `401 Unauthorized`.
   - Stub brand-new Google Supabase JWT (`token-google-2`, `userId2` != `userId1`, **same** `email = "lina.google@gmail.com"`) -> `GET /api/v1/users/me` -> `200 OK`, assert `payload.id == userId2`, `payload.authProvider == "GOOGLE"`, `payload.active == true`.

2. In `backend/src/test/java/com/ma/backend/e2e/StorefrontAndAdminJourneyIntegrationTest.java`, add `adminUsersFilterByAuthProviderMatchesPrimaryAndLinkedGoogleUsers()`:
   - Insert 3 users:
     - `emailOnlyUser` (`auth_provider = 'EMAIL'`, `linked_providers = 'EMAIL'`)
     - `googleOnlyUser` (`auth_provider = 'GOOGLE'`, `linked_providers = 'GOOGLE'`)
     - `linkedUser` (`auth_provider = 'EMAIL'`, `linked_providers = 'EMAIL,GOOGLE'`)
   - Call `GET /api/v1/admin/users?authProvider=GOOGLE` as `ROLE_ADMIN` -> `200 OK`, assert `totalElements == 2` and returned IDs contain `googleOnlyUser` and `linkedUser` (and NOT `emailOnlyUser`).
   - Call `GET /api/v1/admin/users?authProvider=EMAIL` -> assert `totalElements` includes `emailOnlyUser` and `linkedUser` (and `adminUser` inserted for the test), and NOT `googleOnlyUser`.

**Step 2: Run E2E tests**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=CustomerEcommerceJourneyIntegrationTest,StorefrontAndAdminJourneyIntegrationTest
```
Expected: PASS.

**Step 3: Create `docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md` and update documentation**

1. Create `docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md` containing these exact sections:
   - **Section 1: End-to-End Architecture & Auth Sequence** (Flutter Native ID Token + Web PKCE -> Supabase Auth -> Spring Boot Resource Server -> `public.users`).
   - **Section 2: Google Cloud Console Setup (Step-by-Step)**:
     - OAuth Consent Screen (External, scopes: `openid`, `.../auth/userinfo.email`, `.../auth/userinfo.profile`, Authorized domain: `<project-ref>.supabase.co`).
     - **Web Application OAuth Client ID** (REQUIRED for BOTH Web Admin and Flutter `serverClientId`):
       - Authorized JavaScript origins: `http://localhost:5173`, `http://localhost:3000`, `https://<your-admin-domain>`
       - Authorized Redirect URI: `https://<project-ref>.supabase.co/auth/v1/callback`
       - Record **Web Client ID** and **Web Client Secret**.
     - **Android OAuth Client ID** (Package name e.g. `com.ma.ecommerce` + Debug SHA-1 via `keytool -list -v -keystore ~/.android/debug.keystore` AND Release/Play App Signing SHA-1 from Google Play Console).
     - **iOS OAuth Client ID** (Bundle ID + Reversed Client ID URL scheme for `Info.plist`).
   - **Section 3: Supabase Dashboard Configuration**:
     - **Authentication -> Providers -> Google**: Toggle **Enabled**, paste **Web Client ID** (plus **iOS Client ID** comma-separated if using native iOS `signInWithIdToken`) and **Web Client Secret**.
     - **Authentication -> URL Configuration**: Set Site URL and Additional Redirect URLs (e.g. `http://localhost:5173/auth/callback`, `https://<your-admin-domain>/auth/callback`, and mobile deep link `com.ma.ecommerce://login-callback/` if using fallback browser OAuth).
     - **Authentication -> Settings**: Verify **Automatic Identity Linking** is ON so verified Google emails automatically merge into an existing `auth.users` UUID without duplicate accounts.
     - **Admin RBAC Rule**: Google accounts always provision as `ROLE_CUSTOMER`; promote admins via PostgreSQL or `PATCH /api/v1/admin/users/{userId}/role`.
   - **Section 4: Flutter Mobile Integration (`Ecormmerce_MA` — Android & iOS)**:
     - Dependencies: `supabase_flutter`, `google_sign_in`, `crypto` (for SHA-256 nonce).
     - Pass `--dart-define=GOOGLE_WEB_CLIENT_ID=...` and `--dart-define=GOOGLE_IOS_CLIENT_ID=...` (never hardcode secrets; Web Client ID is public, Web Client Secret lives ONLY in Supabase Dashboard!).
     - Android `build.gradle` / SHA-1 & iOS `Info.plist` (`GIDClientID`, `GIDServerClientID`, `CFBundleURLTypes`).
     - Complete `GoogleAuthService` Dart snippet:
       - Generates cryptographic `rawNonce` + SHA-256 `hashedNonce`.
       - Calls `GoogleSignIn(clientId: iosClientId, serverClientId: webClientId)` -> `signIn()` -> `authentication` (`idToken`, `accessToken`).
       - Calls `supabase.auth.signInWithIdToken(provider: OAuthProvider.google, idToken: idToken, accessToken: accessToken, nonce: rawNonce)`.
       - Immediately calls `GET /api/v1/users/me` with `Authorization: Bearer <accessToken>` to hydrate `UserResponse` (`role`, `authProvider`, `linkedProviders`).
       - Sign-out helper calls BOTH `googleSignIn.signOut()` and `supabase.auth.signOut()` so the account picker appears on next sign-in.
       - UI rule: hide "Change Password" when `!user.linkedProviders.contains('EMAIL')`.
       - **App Store Review Note (Guideline 4.8):** Before publishing to Apple App Store with Google Login on iOS, also enable Sign in with Apple (already forward-compatible via `AuthProvider.OTHER` or a future `APPLE` enum value).
   - **Section 5: Web Admin Portal Integration (React / Angular / Next.js)**:
     - `supabase.auth.signInWithOAuth({ provider: 'google', options: { redirectTo: window.location.origin + '/auth/callback' } })`.
     - `/auth/callback` handler waits for Supabase session exchange, calls `GET /api/v1/users/me`, checks `payload.role === 'ROLE_ADMIN'` (or `ROLE_STAFF`), and if `ROLE_CUSTOMER`, displays "Admin access required" and calls `supabase.auth.signOut()`.
   - **Section 6: End-to-End Verification Checklist & Troubleshooting Matrix**:
     - `ApiException: 10` (Android SHA-1 or package name mismatch).
     - `Passed nonce and nonce in id_token should either both exist or not` (Supabase "Skip nonce checks" vs passing `rawNonce`).
     - `401 Unauthorized` / invalid audience (`SUPABASE_JWT_AUDIENCES=authenticated` vs sending `anon` key).
     - `401 Account identity conflict` (Automatic Linking disabled in Supabase or stale seeded `public.users` row with wrong UUID).
     - `403 Forbidden` on Admin Portal (user is still `ROLE_CUSTOMER`).

2. Update `docs/IDENTITY_AND_USER_PROVISIONING.md`:
   - Document Google OAuth JWT claims (`app_metadata.provider`, `app_metadata.providers`, `picture`, `given_name`/`family_name`, `email_verified`), `auth_provider` & `linked_providers` columns, non-destructive returning-user backfill with zero-write steady state, `aud=authenticated` enforcement, and account-deletion + Google re-signup behavior.

3. Update `docs/API_CONTRACT_AND_DATABASE_SCHEMA.md`:
   - Section 1: note ES256 JWKS + `aud=authenticated` verification and Google OAuth support via Supabase Auth.
   - Section 2.3: add `authProvider` and `linkedProviders` to the `UserResponse` JSON example.
   - Section 2.5: note `AdminUserFilterRequest` supports `searchTerm`, `role`, `active`, and `authProvider` (`EMAIL`, `GOOGLE`, `OTHER`).
   - Do **not** alter implemented route table rows in a way that breaks `ApiContractDocumentationTest`.

4. Update `docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`:
   - Add Section 3.x covering Google Sign-In (`google_sign_in` + `signInWithIdToken`), checking `linkedProviders.contains('EMAIL')` for password UI, and linking to `docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md`.

5. Update `ReadMe.md`:
   - Add `[Google Account Login End-to-End Guide](docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md)` to Further Documentation and add `SUPABASE_JWS_ALGORITHMS` / `SUPABASE_JWT_AUDIENCES` to the Environment Variables table.

**Step 4: Run full verification suite**

Run (from `backend/`):
```powershell
.\mvnw.cmd test -Dtest=AuthProviderTest,FlywayMigrationVerificationTest,SupabaseJwtAuthenticationConverterTest,UserServiceImplTest,UserControllerTest,ApiContractDocumentationTest,CustomerEcommerceJourneyIntegrationTest,StorefrontAndAdminJourneyIntegrationTest
```
Then run the full test suite (from `backend/`):
```powershell
.\mvnw.cmd test
```
Expected: ALL tests PASS with `0` failures and `0` errors.

**Step 5: Commit**

```powershell
git add backend/src/test/java/com/ma/backend/e2e/CustomerEcommerceJourneyIntegrationTest.java backend/src/test/java/com/ma/backend/e2e/StorefrontAndAdminJourneyIntegrationTest.java docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md docs/IDENTITY_AND_USER_PROVISIONING.md docs/API_CONTRACT_AND_DATABASE_SCHEMA.md docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md ReadMe.md
git commit -m "test,docs(auth): add Google OAuth E2E tests and end-to-end integration guide`n`nCo-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>"
```

---

## Verification Summary & Definition of Done

- [ ] `AuthProvider` enum (`EMAIL`, `GOOGLE`, `OTHER`) + normalization helpers unit-tested.
- [ ] Additive Flyway migration `V1_13__user_auth_providers.sql` verified via `FlywayMigrationVerificationTest` and `verify-flyway-migrations.ps1`.
- [ ] `application-supabase.properties` enforces `aud=authenticated` and configurable `jws-algorithms` (`ES256` default).
- [ ] `UserProvisioningServiceImpl` safely maps Google OIDC metadata (`full_name`/`name`/`given_name`+`family_name`, `avatar_url`/`picture` HTTPS-only), rejects explicitly unverified Google emails, syncs linked providers non-destructively, performs zero writes on steady-state requests, and preserves server-only RBAC.
- [ ] `UserResponse` returns `authProvider` and `linkedProviders`; `GET /api/v1/admin/users?authProvider=GOOGLE` filters primary and linked Google users.
- [ ] End-to-end tests verify Google first login, edit preservation, RBAC isolation, account deletion + re-signup with the same Gmail, and Admin filtering.
- [ ] `ApiContractDocumentationTest` and full `.\mvnw.cmd test` pass green.
- [ ] Complete setup & client integration guide published in `docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md`.
- [ ] PR targets `development` only (never `main`), with `Co-Authored-By: DeepSeek V4.1 Flash 1214 Free <noreply@opencode.ai>` on every commit.
