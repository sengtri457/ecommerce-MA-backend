# MA E-Commerce Backend

Spring Boot 4 (Java 21) modular monolith backend with PostgreSQL/PostGIS, Flyway migrations, and optional Supabase Auth/Storage integration.

## Prerequisites

- Java 21
- Docker Desktop (for local PostgreSQL + PostGIS and Redis)

## Spring Profiles

| Profile | Purpose | Auth Mode | Database |
|---|---|---|---|
| `default` / `local` | Local development against Docker Compose | `dev-basic` (in-memory dev users) | Local PostgreSQL (`ma_ecommerce_db`) |
| `test` | Isolated automated tests (`@ActiveProfiles("test")`) | `dev-basic` | In-memory H2 (PostgreSQL compatibility mode) |
| `supabase` | Staging / production backed by Supabase | `supabase-jwt` | Supabase PostgreSQL (`sslmode=require`) |

## Quick Start (Local Profile)

1. Copy `.env.example` to `.env` (optional; local defaults already match `docker-compose.yml`).
2. Start PostgreSQL (PostGIS) and Redis:
   ```powershell
   docker compose up -d
   ```
3. Run the backend (uses local defaults, or explicitly pass `--spring.profiles.active=local`):
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
4. Verify health and API docs:
   - Health: `http://localhost:8080/actuator/health` (`.../liveness`, `.../readiness`)
   - Scalar API Docs: `http://localhost:8080/scalar`
5. Build container image (optional):
   ```powershell
   docker build -t ma-backend:dev ./backend
   ```

## Further Documentation

- [REST API Contract & Implementation Reference](docs/API_CONTRACT_AND_DATABASE_SCHEMA.md)
- [Identity Lifecycle & User Provisioning](docs/IDENTITY_AND_USER_PROVISIONING.md)
- [Google Account Login End-to-End Guide](docs/GOOGLE_LOGIN_END_TO_END_GUIDE.md)
- [Database Migration & Constraint Verification](docs/DATABASE_MIGRATION_AND_CONSTRAINT_VERIFICATION.md)
- [Inventory Reservation & Concurrency Architecture](docs/INVENTORY_RESERVATION_ARCHITECTURE.md)
- [Order Lifecycle & State Machine](docs/ORDER_LIFECYCLE_STATE_MACHINE.md)
- [Bakong KHQR Payment Architecture](docs/BAKONG_KHQR_PAYMENT_ARCHITECTURE.md)
- [Payment Expiry & Inventory Release Worker](docs/PAYMENT_EXPIRY_WORKER.md)
- [Deployment & Release Checklist](docs/DEPLOYMENT_AND_RELEASE_CHECKLIST.md)

## Running Tests (Isolated `test` Profile)

```powershell
cd backend
.\mvnw.cmd test
```

## Running with the `supabase` Profile

Set the required Supabase environment variables (never commit `.env` or real secrets), then start with:

```powershell
$env:SPRING_PROFILES_ACTIVE="supabase"
cd backend
.\mvnw.cmd spring-boot:run
```

## Environment Variables

| Variable | Profile(s) | Default / Example | Description |
|---|---|---|---|
| `SPRING_PROFILES_ACTIVE` | All | `local` | Active Spring profile (`local`, `test`, `supabase`) |
| `APP_SECURITY_MODE` | `default`, `local` | `dev-basic` | `dev-basic` or `supabase-jwt` |
| `APP_CORS_ALLOWED_ORIGINS` | All | `http://localhost:5173,http://localhost:3000,http://localhost:9000` | Comma-separated allowed CORS origins |
| `DB_NAME` | Compose, `local` | `ma_ecommerce_db` | Local PostgreSQL database name |
| `DB_PORT` | Compose, `local` | `5432` | Local PostgreSQL host port |
| `DB_URL` | `default`, `local` | `jdbc:postgresql://localhost:5432/ma_ecommerce_db` | Local JDBC connection URL |
| `DB_USERNAME` | Compose, `local` | `ma_admin` | Local PostgreSQL username |
| `DB_PASSWORD` | Compose, `local` | `ma_secret_password_2026` | Local PostgreSQL password (dev-only default) |
| `SUPABASE_PROJECT_REF` | `supabase` | `your-project-ref` | Supabase project reference for JWKS/issuer URLs |
| `SUPABASE_JWS_ALGORITHMS` | `supabase` | `ES256` | Allowed JWT signing algorithm(s) (keep non-blank; blank falls back to `RS256`) |
| `SUPABASE_JWT_AUDIENCES` | `supabase` | `authenticated` | Expected JWT `aud` claim(s) (keep non-blank; blank skips audience check) |
| `SUPABASE_URL` | `supabase` | `https://your-project-ref.supabase.co` | Supabase base URL for Storage API |
| `SUPABASE_SERVICE_ROLE_KEY` | `supabase` | *(required secret)* | Supabase service role key for Storage |
| `SUPABASE_DB_HOST` | `supabase` | `aws-0-ap-southeast-1.pooler.supabase.com` | Supabase PostgreSQL host |
| `SUPABASE_DB_PORT` | `supabase` | `5432` | Supabase PostgreSQL port |
| `SUPABASE_DB_NAME` | `supabase` | `postgres` | Supabase PostgreSQL database name |
| `SUPABASE_DB_USER` | `supabase` | `postgres.your-project-ref` | Supabase PostgreSQL username |
| `SUPABASE_DB_PASSWORD` | `supabase` | *(required secret)* | Supabase PostgreSQL password |
| `SUPABASE_PRODUCT_BUCKET` | All | `catalog-media` | Supabase Storage bucket name |
| `BAKONG_API_BASE_URL` | All | `https://api-bakong.nbc.gov.kh` | NBC Bakong Open API base URL |
| `BAKONG_API_TOKEN` | `supabase` / Live | *(optional secret)* | Bearer token for `check_transaction_by_md5` |
| `BAKONG_MERCHANT_ACCOUNT_ID` | All | `ma_atelier@bkrt` | Merchant Bakong account ID for KHQR |
| `BAKONG_KHQR_EXPIRY_MINUTES` | All | `5` | Dynamic KHQR validity duration (minutes) |
| `PAYMENT_EXPIRY_WORKER_ENABLED` | All | `true` (`false` in `test`) | Enables scheduled unpaid-order expiry worker |
| `PAYMENT_EXPIRY_MINUTES` | All | `5` | Order & reservation expiry TTL (minutes) |
| `PAYMENT_EXPIRY_GRACE_SECONDS` | All | `30` | Grace window past expiry before auto-cancel |
| `PAYMENT_EXPIRY_POLL_INTERVAL_MS` | All | `60000` | Delay between worker sweeps (ms) |
| `REFUND_WINDOW_DAYS` | All | `7` | Customer refund eligibility window after payment (days) |
| `PAYMENT_VERIFY_COOLDOWN_MS` | All | `3000` | Cooldown between customer KHQR verify requests (ms) |
| `SUPABASE_CONNECT_TIMEOUT_MS` | All | `5000` | Supabase Storage HTTP connect timeout (ms) |
| `SUPABASE_READ_TIMEOUT_MS` | All | `15000` | Supabase Storage HTTP read timeout (ms) |
