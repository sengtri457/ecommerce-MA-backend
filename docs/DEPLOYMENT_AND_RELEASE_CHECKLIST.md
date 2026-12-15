# Deployment & Release Checklist (Development / Staging)

Practical operational guide for running, verifying, containerizing, and recovering the **MA E-Commerce Backend**.

## 1. Local Development Startup

1. Start local PostgreSQL 16 + PostGIS 3.4 and Redis:
   ```powershell
   docker compose up -d
   ```
2. Run the application (`local` profile, `dev-basic` auth):
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
3. Verify Flyway migrations (`V1`–`V1_8`), Hibernate schema validation, and SQL assertions against disposable real Postgres:
   ```powershell
   .\backend\scripts\verify-flyway-migrations.ps1
   ```

## 2. Container Build & Run (`backend/Dockerfile`)

```powershell
docker build -t ma-backend:dev ./backend
docker run --rm -p 8080:8080 --env-file .env ma-backend:dev
```

For staging/production (`SPRING_PROFILES_ACTIVE=supabase`), always override `APP_CORS_ALLOWED_ORIGINS` (avoid `localhost`), configure `SUPABASE_*` credentials, and set `BAKONG_API_TOKEN` for live payment verification.

## 3. Health Probes & Request Tracing

- **Overall health:** `GET /actuator/health`
- **Liveness probe:** `GET /actuator/health/liveness`
- **Readiness probe:** `GET /actuator/health/readiness`
- **Request tracing:** Pass `X-Request-ID` on requests (or let `RequestIdFilter` generate a UUID); every console log line emits `[requestId]` from SLF4J MDC and echoes `X-Request-ID` in the response header.

## 4. Database Backup & Restore

```bash
# Backup (PostgreSQL custom archive format)
pg_dump "$DATABASE_URL" --format=custom --no-owner --file="backup_$(date +%Y%m%d_%H%M%S).dump"

# Restore into target database
pg_restore --dbname="$TARGET_DATABASE_URL" --no-owner --clean --if-exists backup_file.dump
```

## 5. Pre-Merge CI Checks

Every PR targeting `development` runs two automated jobs in `.github/workflows/backend-ci.yml`:
1. `Maven Build & Test` (`./mvnw -B test` — unit, contract, migration alignment, and full HTTP E2E integration tests)
2. `PostgreSQL 16 + PostGIS Flyway Verify` (`PostgresFlywaySmokeTest` + `backend/scripts/verify-schema.sql`)
