# Google Account Login — End-to-End Integration & Operations Guide

This runbook covers configuring, running, and troubleshooting **Google Account Sign-In** end-to-end across **Google Cloud Console**, **Supabase Auth (GoTrue)**, **Spring Boot 4.1.2 Resource Server**, **PostgreSQL (`public.users`)**, **Flutter Mobile (`Ecormmerce_MA` — Android & iOS)**, and the **Web Admin Portal**.

---

## 1. End-to-End Architecture & Auth Sequence

The platform uses a **Dual-Power Architecture** where **Supabase Auth** is the sole Identity Provider (Google OAuth/OIDC + Email/Password) and **Spring Boot** operates as a stateless OAuth2 Resource Server. No custom `/api/v1/auth/google` token-exchange endpoint, password store, or refresh-token table exists in Spring Boot; Supabase Storage, Realtime, RLS, and `DELETE /api/v1/users/me` all continue to share the canonical `auth.users.id` UUID.

```mermaid
sequenceDiagram
    autonumber
    participant User as Shopper / Admin
    participant Client as Flutter App (Native) / Web Portal
    participant Google as Google OIDC
    participant Supa as Supabase Auth (GoTrue)
    participant API as Spring Boot Resource Server
    participant DB as PostgreSQL (public.users)

    alt Flutter Mobile (Android / iOS — google_sign_in v6)
        User->>Client: Tap "Continue with Google"
        Client->>Google: Native GoogleSignIn (idToken + accessToken)
        Google-->>Client: Google ID Token (email, name, picture)
        Client->>Supa: supabase.auth.signInWithIdToken(google, idToken, accessToken)
    else Web Admin Portal (PKCE)
        User->>Client: Click "Continue with Google"
        Client->>Supa: supabase.auth.signInWithOAuth(google, redirectTo=/auth/callback)
        Supa->>Google: OAuth2 Authorization Code + PKCE Flow
        Google-->>Supa: ID Token + Profile
        Supa-->>Client: Redirect /auth/callback?code=... -> Session
    end

    Supa-->>Client: Supabase ES256 JWT (sub=UUID, aud=authenticated, app_metadata)
    Client->>API: GET /api/v1/users/me (Authorization: Bearer <JWT>)
    API->>API: Verify ES256 signature (JWKS), iss, exp, aud=authenticated
    API->>DB: Resolve/Provision public.users by id = sub
    Note over API,DB: First login: INSERT ROLE_CUSTOMER + auth_provider=GOOGLE + safe metadata.<br/>Linked login: merge/sync linked_providers + backfill blank fields only.<br/>Steady state: 1 SELECT, 0 DB writes.
    API-->>Client: 200 OK UserResponse (role, authProvider, linkedProviders)
```

### Key Backend Invariants (`V1_13` & `UserProvisioningServiceImpl`)

- **Database Schema (`V1_13__user_auth_providers.sql`):**
  - `auth_provider VARCHAR(30) NOT NULL DEFAULT 'EMAIL'` (`AuthProvider` enum: `EMAIL`, `GOOGLE`, `OTHER`, constrained by `chk_users_auth_provider_valid`, indexed by `idx_users_auth_provider`).
  - `linked_providers VARCHAR(255) NOT NULL DEFAULT 'EMAIL'` (sorted, deduplicated comma-separated canonical tokens such as `EMAIL`, `GOOGLE`, `EMAIL,GOOGLE`, constrained by `chk_users_linked_providers_non_blank`).
- **Provider Derivation:** `primary` is derived from `app_metadata.provider`, falling back to the first non-blank entry in `app_metadata.providers` (avoiding a phantom `EMAIL` provider on Google-only accounts).
- **Immutability & Non-Destructive Sync:** `auth_provider` stays immutable once set on returning users (only backfilled if `null`). `linked_providers` is replaced only when `app_metadata.providers` is non-empty; when omitted while an explicit `provider` is present, `primary` is merged into existing `linked_providers` instead of clobbering it.
- **Zero-Write Steady State:** On returning logins where `auth_provider`, `linked_providers`, and all extracted profile fields are unchanged (or already populated), zero SQL writes occur.
- **Safe Profile Mapping:** Extracts `full_name` -> `name` -> `given_name` + `family_name`; phone from `user_metadata.phone_number` -> `user_metadata.phone` -> top-level `phone`; avatar from `avatar_url` -> `picture`, accepting only the first valid `https://` URL with a non-blank host, no userinfo (`user:pass@`), and length `<= 2048`. Only blank fields are backfilled on returning logins.
- **Isolated Transactions for Race Recovery:** `UserProvisioningServiceImpl.resolveOrProvisionFromJwt` intentionally omits an outer `@Transactional` so each repository call runs in its own transaction. A concurrent first-login `DataIntegrityViolationException` on `saveAndFlush` rolls back cleanly instead of poisoning the PostgreSQL session (`SQLState 25P02` / `UnexpectedRollbackException`), allowing safe re-read recovery.
- **Server-Controlled Privilege & Verification:** First logins always receive `ROLE_CUSTOMER`, `active = true`, and `tier = "Member"`. For Google identities, any present `user_metadata.email_verified` value other than boolean `true` or case-insensitive `"true"` is rejected (`401 Unauthorized`). Because `user_metadata` is client-editable in Supabase, **authoritative Google email verification must also be enforced in Supabase Auth provider settings**.

---

## 2. Google Cloud Console Setup (Step-by-Step)

1. Open [Google Cloud Console](https://console.cloud.google.com/) and select or create your project.
2. **Configure the OAuth Consent Screen** (*APIs & Services -> OAuth consent screen*):
   - Choose **External** (or **Internal** if restricted to Google Workspace).
   - Fill in **App name**, **User support email**, and **Developer contact information**.
   - Add **Scopes**:
     - `openid`
     - `https://www.googleapis.com/auth/userinfo.email`
     - `https://www.googleapis.com/auth/userinfo.profile`
   - Under **Authorized domains**, add `<project-ref>.supabase.co` (replace `<project-ref>` with your Supabase project reference) plus your Web Admin domain.
   - Add test users while the app is in **Testing** mode; publish to **In production** before public launch.
3. **Create a Web Application OAuth Client ID** *(required for BOTH Web Admin AND Flutter `serverClientId`)*:
   - Go to *APIs & Services -> Credentials -> Create Credentials -> OAuth client ID*.
   - Application type: **Web application**.
   - **Authorized JavaScript origins:**
     - `http://localhost:5173` (local dev; add your other local ports if needed)
     - `https://<your-admin-domain>` (production Web Admin)
   - **Authorized redirect URIs:**
     - `https://<project-ref>.supabase.co/auth/v1/callback`
   - Click **Create** and record both:
     - **Web Client ID** (`GOOGLE_WEB_CLIENT_ID`)
     - **Web Client Secret** (paste only into Supabase Dashboard — never commit or ship in mobile/web bundles)
4. **Create an Android OAuth Client ID** *(for Flutter Android native sign-in)*:
   - Application type: **Android**.
   - **Package name:** exact `applicationId` from `android/app/build.gradle` (e.g., `com.example.ecormmerce_ma`).
   - **SHA-1 certificate fingerprint:**
     - *Debug keystore (Windows PowerShell):*
       ```powershell
       keytool -list -v -keystore "$env:USERPROFILE\.android\debug.keystore" -alias androiddebugkey -storepass android -keypass android
       ```
     - *Debug keystore (macOS / Linux):*
       ```bash
       keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android
       ```
     - *Release / Production:* Create a **second** Android OAuth Client ID (same package name) using the **App signing key certificate SHA-1** from *Google Play Console -> Release -> Setup -> App signing* (and/or your upload keystore SHA-1 for internal APKs).
5. **Create an iOS OAuth Client ID** *(for Flutter iOS native sign-in)*:
   - Application type: **iOS**.
   - **Bundle ID:** exact iOS Bundle Identifier from Xcode (`Runner.xcodeproj`).
   - Click **Create** and record:
     - **iOS Client ID** (`GOOGLE_IOS_CLIENT_ID`, e.g., `123456-abc.apps.googleusercontent.com`)
     - **iOS URL scheme** (reversed Client ID, e.g., `com.googleusercontent.apps.123456-abc`)

---

## 3. Supabase Dashboard Configuration

1. **Enable Google Provider** (*Authentication -> Providers -> Google*):
   - Toggle **Enable Sign in with Google** **ON**.
   - **Client IDs:** paste the **Web Client ID**. For native iOS `signInWithIdToken`, append the **iOS Client ID** as a comma-separated list:
     ```text
     <GOOGLE_WEB_CLIENT_ID>,<GOOGLE_IOS_CLIENT_ID>
     ```
   - **Client Secret (for OAuth):** paste the **Web Client Secret**.
   - **Skip nonce checks:**
     - **With Flutter `google_sign_in` v6 (used in Section 4.5):** turn **Skip nonce checks ON** in Supabase Dashboard. The native iOS Google Sign-In SDK generates an internal nonce without exposing it back to Dart, so `google_sign_in` v6 cannot pass a matching `rawNonce` to Supabase.
     - **With nonce-capable flows (`google_sign_in` v7+, custom native wrappers, or browser PKCE `signInWithOAuth`):** leave **Skip nonce checks OFF** and send your own SHA-256 `hashedNonce` to Google along with the matching `rawNonce` to `signInWithIdToken`.
   - **Authoritative email verification:** enforce Google verified-email policy in Supabase Auth provider settings. Do **not** rely solely on `user_metadata.email_verified` because `user_metadata` is editable by the signed-in client in Supabase.
   - Click **Save**.
2. **URL Configuration** (*Authentication -> URL Configuration*):
   - **Site URL:** `https://<your-admin-domain>` (or `http://localhost:5173` during local development).
   - **Additional Redirect URLs:** add all allowed callback URLs:
     - `http://localhost:5173/auth/callback`
     - `https://<your-admin-domain>/auth/callback`
     - `<your-app-scheme>://login-callback` *(optional mobile deep-link fallback if ever using browser OAuth on mobile)*
3. **Automatic Identity Linking:**
   - Ensure **Automatic Identity Linking** is **ON** in Supabase Auth settings so a shopper who previously signed up with Email/Password and later taps **Continue with Google** using the same verified Gmail address merges onto the existing `auth.users.id` UUID instead of throwing an identity conflict.
4. **Spring Boot JWT Validation Environment Variables (`supabase` profile):**
   Keep both of the following **non-blank** in production (`backend/src/main/resources/application-supabase.properties`):
   ```env
   SUPABASE_PROJECT_REF=<project-ref>
   SUPABASE_JWS_ALGORITHMS=ES256
   SUPABASE_JWT_AUDIENCES=authenticated
   ```
   > [!WARNING]
   > Leaving `SUPABASE_JWT_AUDIENCES` blank **skips JWT audience validation**, and leaving `SUPABASE_JWS_ALGORITHMS` blank causes Spring Security to fall back to `RS256`, which rejects Supabase's `ES256` tokens with `401 Unauthorized`.
5. **Admin RBAC Promotion Rule:**
   Google logins **always** provision `public.users.role = 'ROLE_CUSTOMER'`. Promote administrators explicitly in PostgreSQL after their first sign-in:
   ```sql
   UPDATE public.users
   SET role = 'ROLE_ADMIN', is_active = TRUE, updated_at = NOW()
   WHERE email = 'admin@yourdomain.com';
   ```

---

## 4. Flutter Mobile Integration (`Ecormmerce_MA` — Android & iOS)

### 4.1 Dependencies (`pubspec.yaml`)

```yaml
dependencies:
  supabase_flutter: ^2.8.0
  google_sign_in: ^6.2.2
  # Optional: only needed if migrating to a nonce-capable flow (e.g., google_sign_in v7+)
  # crypto: ^3.0.5
```

### 4.2 Build-Time Client IDs (`--dart-define`)

Do **not** hardcode secrets or Web Client Secrets in Flutter. Pass public OAuth client IDs via `--dart-define`:

```powershell
flutter run `
  --dart-define=GOOGLE_WEB_CLIENT_ID=<web-client-id>.apps.googleusercontent.com `
  --dart-define=GOOGLE_IOS_CLIENT_ID=<ios-client-id>.apps.googleusercontent.com
```

### 4.3 Android Configuration Notes

- Confirm `applicationId` in `android/app/build.gradle` matches the Android OAuth Client ID package name in Google Cloud Console.
- Verify both your **debug SHA-1** and **Play App Signing release SHA-1** are registered as Android OAuth Client IDs (otherwise Google Sign-In fails with `ApiException: 10`).
- No client secret is placed in Android resources.

### 4.4 iOS Configuration (`ios/Runner/Info.plist`)

Add `GIDClientID`, `GIDServerClientID`, and the reversed iOS Client ID URL scheme under `CFBundleURLTypes`:

```xml
<key>GIDClientID</key>
<string>&lt;ios-client-id&gt;.apps.googleusercontent.com</string>
<key>GIDServerClientID</key>
<string>&lt;web-client-id&gt;.apps.googleusercontent.com</string>
<key>CFBundleURLTypes</key>
<array>
  <dict>
    <key>CFBundleTypeRole</key>
    <string>Editor</string>
    <key>CFBundleURLSchemes</key>
    <array>
      <string>com.googleusercontent.apps.&lt;ios-client-id-prefix&gt;</string>
    </array>
  </dict>
</array>
```

> [!IMPORTANT]
> **Apple App Store Guideline 4.8:** Before releasing an iOS build that offers **Continue with Google**, you must also offer an equivalent privacy-preserving sign-in option such as **Sign in with Apple** (unless an explicit App Store exemption applies).

### 4.5 Complete `GoogleAuthService` Snippet

```dart
import 'package:dio/dio.dart';
import 'package:google_sign_in/google_sign_in.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

class GoogleAuthService {
  GoogleAuthService({
    required this.supabase,
    required this.dio,
  });

  final SupabaseClient supabase;
  final Dio dio;

  static const _webClientId = String.fromEnvironment('GOOGLE_WEB_CLIENT_ID');
  static const _iosClientId = String.fromEnvironment('GOOGLE_IOS_CLIENT_ID');

  GoogleSignIn _createGoogleSignIn() => GoogleSignIn(
        clientId: _iosClientId.isEmpty ? null : _iosClientId,
        serverClientId: _webClientId,
        scopes: const ['email', 'profile', 'openid'],
      );

  /// Signs in natively with Google (google_sign_in v6), exchanges the ID token
  /// with Supabase Auth, and immediately hydrates the canonical backend profile
  /// from GET /api/v1/users/me.
  ///
  /// Requires "Skip nonce checks" ON in Supabase Dashboard -> Google Provider
  /// because google_sign_in v6 does not expose a Dart nonce parameter on iOS/Android.
  Future<Map<String, dynamic>?> signInWithGoogle() async {
    final googleSignIn = _createGoogleSignIn();

    final googleUser = await googleSignIn.signIn();
    if (googleUser == null) {
      return null; // User cancelled the dialog.
    }

    final googleAuth = await googleUser.authentication;
    final idToken = googleAuth.idToken;
    final accessToken = googleAuth.accessToken;
    if (idToken == null || idToken.isEmpty) {
      throw const AuthException('Google Sign-In did not return an ID token.');
    }

    await supabase.auth.signInWithIdToken(
      provider: OAuthProvider.google,
      idToken: idToken,
      accessToken: accessToken,
    );

    // Immediately hydrate public.users (provisions first-time Google customers & returns role/linkedProviders).
    final response = await dio.get('/users/me');
    return Map<String, dynamic>.from(response.data['payload'] as Map);
  }

  /// Dual sign-out clears both the cached native Google account and the Supabase session.
  Future<void> signOut() async {
    final googleSignIn = _createGoogleSignIn();
    await Future.wait([
      googleSignIn.signOut(),
      supabase.auth.signOut(),
    ]);
  }
}
```

> [!TIP]
> **Migrating to a nonce-capable SDK (`google_sign_in` v7+ / custom native wrapper):** Generate a random `rawNonce` (`Random.secure()`), compute `hashedNonce = sha256.convert(utf8.encode(rawNonce)).toString()` using `crypto`, pass `hashedNonce` to Google, pass `nonce: rawNonce` to `supabase.auth.signInWithIdToken(...)`, and turn **Skip nonce checks OFF** in Supabase Dashboard.

### 4.6 UI Rule for Password Settings

Read `linkedProviders` (`List<String>`) from `GET /api/v1/users/me`:

```dart
final linkedProviders = List<String>.from(user['linkedProviders'] ?? const []);
final canChangePassword = linkedProviders.contains('EMAIL');
```

Hide **"Change Password"** whenever `!canChangePassword` (Google-only accounts have no Supabase password).

---

## 5. Web Admin Portal Integration (React / Angular / Next.js)

Web apps use **PKCE `signInWithOAuth`** via `@supabase/supabase-js`.

### 5.1 Trigger Google Sign-In

```ts
import { createClient } from '@supabase/supabase-js';

export const supabase = createClient(
  import.meta.env.VITE_SUPABASE_URL,
  import.meta.env.VITE_SUPABASE_ANON_KEY,
  {
    auth: {
      flowType: 'pkce',
      detectSessionInUrl: true,
    },
  }
);

export async function signInAdminWithGoogle() {
  const { error } = await supabase.auth.signInWithOAuth({
    provider: 'google',
    options: {
      redirectTo: `${window.location.origin}/auth/callback`,
    },
  });
  if (error) {
    throw error;
  }
}
```

### 5.2 `/auth/callback` Handler (Session Exchange + Role Gate)

```ts
export async function handleAuthCallback(apiBaseUrl: string) {
  const params = new URLSearchParams(window.location.search);
  const code = params.get('code');

  if (code) {
    const { error } = await supabase.auth.exchangeCodeForSession(code);
    if (error) {
      throw error;
    }
  }

  const {
    data: { session },
    error: sessionError,
  } = await supabase.auth.getSession();

  if (sessionError || !session) {
    throw new Error('Authentication session could not be established.');
  }

  const res = await fetch(`${apiBaseUrl}/users/me`, {
    headers: { Authorization: `Bearer ${session.access_token}` },
  });

  if (!res.ok) {
    await supabase.auth.signOut();
    throw new Error('Failed to load user profile.');
  }

  const body = await res.json();
  const user = body.payload;

  // Google logins always provision ROLE_CUSTOMER until promoted in PostgreSQL.
  // Note: ROLE_STAFF does not currently have /api/v1/admin/** access.
  if (user.role !== 'ROLE_ADMIN') {
    await supabase.auth.signOut();
    throw new Error('Admin access required. Contact an administrator to promote your account.');
  }

  return user;
}
```

---

## 6. End-to-End Verification Checklist & Troubleshooting Matrix

### Verification Checklist

- [ ] First-time Google login provisions `public.users` with `auth_provider = 'GOOGLE'`, `linked_providers = 'GOOGLE'`, `role = 'ROLE_CUSTOMER'`, `is_active = true`, `full_name`, and HTTPS `avatar_url`.
- [ ] `user_metadata.role = "ROLE_ADMIN"` (if injected by a client) is ignored; calling `GET /api/v1/admin/users` returns `403 Forbidden`.
- [ ] Customer profile edits (`PUT /api/v1/users/me`) survive subsequent Google logins (non-destructive backfill).
- [ ] Linking Google to an existing `EMAIL` account preserves `auth_provider = 'EMAIL'` and updates `linked_providers = 'EMAIL,GOOGLE'`.
- [ ] `GET /api/v1/admin/users?authProvider=GOOGLE` returns both Google-only and `EMAIL,GOOGLE` linked accounts.
- [ ] `DELETE /api/v1/users/me` deletes the Supabase Auth user, anonymizes/deactivates the local row, blocks the old JWT (`401`), and allows clean re-signup with the same Gmail (new `auth.users.id`).
- [ ] Both `SUPABASE_JWS_ALGORITHMS=ES256` and `SUPABASE_JWT_AUDIENCES=authenticated` are set and non-blank in production.
- [ ] Flutter hides **Change Password** when `!linkedProviders.contains('EMAIL')`.
- [ ] Web Admin Portal rejects `ROLE_CUSTOMER` sessions with `"Admin access required"` and signs out.

### Troubleshooting Matrix

| Symptom / Error | Root Cause | Resolution |
|---|---|---|
| Android `ApiException: 10` (`DEVELOPER_ERROR`) | Package name or SHA-1 fingerprint mismatch in Google Cloud Console, or wrong `serverClientId`. | Add an Android OAuth Client ID with the exact `applicationId` and SHA-1 (debug **and** Play App Signing release keys). Confirm `serverClientId` is the **Web** Client ID, not Android Client ID. |
| Supabase `nonce` mismatch error (`Passed nonce and nonce in id_token should either both exist or not`) | With `google_sign_in` v6, the native iOS SDK embeds an internal nonce not exposed to Dart, or `signInWithIdToken` received a `rawNonce` that does not match the SHA-256 `nonce` in the Google ID token. | For `google_sign_in` v6, omit `nonce` in `signInWithIdToken` and turn **Skip nonce checks ON** in Supabase Dashboard -> Google Provider. For nonce-capable flows (`google_sign_in` v7+ / custom wrappers), pass matching `hashedNonce` to Google and `rawNonce` to Supabase and leave **Skip nonce checks OFF**. |
| `401 Unauthorized` / invalid JWT audience or signature | `SUPABASE_JWT_AUDIENCES` is wrong/blank or `SUPABASE_JWS_ALGORITHMS` is blank (defaults to `RS256` while Supabase signs `ES256`). | Set `SUPABASE_JWS_ALGORITHMS=ES256` and `SUPABASE_JWT_AUDIENCES=authenticated` (never blank) and verify `SUPABASE_PROJECT_REF` matches your project. |
| `401 Account identity conflict` | **Automatic Identity Linking** is OFF in Supabase, or a stale active `public.users` row already owns the same normalized `email` under a different `id`. | Enable Automatic Identity Linking in Supabase Auth settings, or reconcile the conflicting `public.users` row with its canonical `auth.users.id`. |
| `403 Forbidden` on Web Admin Portal after Google sign-in | Newly provisioned Google accounts always receive `ROLE_CUSTOMER`. | Promote the user explicitly via SQL (`UPDATE public.users SET role = 'ROLE_ADMIN' WHERE email = '...';`). |
| Avatar URL is `null` after Google sign-in | `avatar_url` / `picture` was non-HTTPS, contained userinfo (`user:pass@`), had a blank host, or exceeded `2048` characters. | Verify the OAuth provider returns a standard `https://lh3.googleusercontent.com/...` URL under 2048 characters. |
