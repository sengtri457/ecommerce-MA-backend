# Database Migration & Constraint Verification

## 1. Migration Inventory

Flyway migrations reside under `backend/src/main/resources/db/migration/` and execute strictly in version order:

| Version | File | Purpose |
|---|---|---|
| `V1` | `V1__initial_schema.sql` | Extensions, `order_status_enum`, 20 core tables, spatial/trigram indexes, rating & `updated_at` triggers, initial seed data |
| `V1.1` | `V1_1__database_audit_fixes.sql` | Soft-delete columns, `store_settings`, `api_keys`, `webhook_subscriptions`, `promotion_usages`, `fn_release_expired_khqr_orders`, updated `fn_sync_product_rating` |
| `V1.2` | `V1_2__security_and_rls_guardrails.sql` | Revokes direct `anon`/`authenticated` PostgREST mutation privileges and enables RLS on all 24 tables |
| `V1.3` | `V1_3__schema_constraints_and_indexes.sql` | Scopes `categories.slug` uniqueness to `(department_id, slug)`, re-seeds dropped Men/Kids categories, adds single-default partial unique indexes, adds business CHECK constraints, and adds missing FK/query indexes |

> **Immutability rule:** `V1`, `V1_1`, and `V1_2` are never edited in place. All schema corrections use additive migrations (`V1_3+`).

## 2. Required PostgreSQL Extensions & Privileges

- **Extensions:** `uuid-ossp`, `postgis` (3.4+ for `GEOMETRY(Point, 4326)` and `GIST` indexes), `pg_trgm` (GIN fuzzy search on product titles/brands).
- **Application connection role:** Spring Boot connects as the schema/table owner (`ma_admin` locally via Docker Compose, or the privileged Supabase Postgres user in `supabase` profile) so Flyway can run DDL and the backend bypasses RLS (`BYPASSRLS` / owner) while PostgREST roles (`anon`, `authenticated`) remain locked down with zero mutation privileges.

## 3. JPA Entity ↔ Schema Verification Matrix

| Entity | Table | Status & Notes |
|---|---|---|
| `User` | `users` | Aligned (`isActive` default `true`, `chk_users_role_valid` covers all 4 `Role` values) |
| `UserAddress` | `user_addresses` | Aligned (`GEOMETRY(Point, 4326)` + `uq_user_addresses_single_default`) |
| `Department` | `departments` | Aligned |
| `Category` | `categories` | Aligned in `V1_3` + `Category.java` (`uq_categories_department_slug`, `TEXT` on `image_url`/`icon_url`) |
| `Subcategory` | `subcategories` | Aligned (`uq_subcategories_category_slug`) |
| `Product` | `products` | Aligned (`V1` + `V1_1` soft-delete columns). Note: `V1` table default for `rating` is `5.0` while `V1_1` `fn_sync_product_rating` resets to `0.0` once reviews are added/deleted. |
| `ProductImage` | `product_images` | Aligned |
| `ProductVariant` | `product_variants` | Aligned (`V1` + `V1_1` soft-delete columns + `chk_variant_price_override_positive`) |

## 4. Rollback Policy & Limitations

- Flyway Community Edition is **forward-only** (no automatic `undo` migrations).
- In shared/production environments:
  1. Take a `pg_dump` snapshot before applying new migrations.
  2. Never delete or edit an applied migration in `flyway_schema_history`.
  3. Roll back unwanted schema changes by authoring a new additive/compensating migration (e.g., `V1_4__...`).

## 5. How to Verify

- **Automated schema & migration contract tests (no external DB required):**
  ```powershell
  cd backend
  .\mvnw.cmd test
  ```
- **Reproducible disposable PostgreSQL/PostGIS verification (requires Docker Compose `ma-ecommerce-postgres` running):**
  ```powershell
  docker compose up -d
  .\backend\scripts\verify-flyway-migrations.ps1
  ```
  This creates a disposable `ma_flyway_verify` database, runs Flyway + Hibernate `ddl-auto=validate` twice (confirming idempotent second startup), runs SQL assertions from `backend/scripts/verify-schema.sql`, and drops `ma_flyway_verify`.
