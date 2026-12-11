# Architecture and Baseline Notes

## Repository baseline from review

The implementation is under `backend/`. The review identified:

- Spring Boot application using Maven.
- PostgreSQL with PostGIS.
- Redis service configured in Docker Compose.
- Flyway database migrations.
- Supabase JWT authentication integration.
- Supabase Storage service for product images.
- Catalog and address modules with controllers, services, repositories, DTOs, and tests.

## Existing implemented areas

### Catalog

The catalog implementation includes public taxonomy/catalog endpoints and administrative catalog/product operations. The reviewed code included product filters and pagination, variants, stock adjustment, image upload, soft deletion/restoration, and product trash operations.

### Address

The address module includes CRUD operations, ownership checks, default-address behavior, coordinate validation, and protection against deleting the current default address.

### Authentication

The JWT converter resolves the application user and role from the database rather than trusting user-editable metadata. However, application-user provisioning and activation need a complete workflow.

### Storage

The Supabase Storage service has baseline validation for empty files, file size, and image signatures for supported formats. Continue using this service rather than duplicating upload logic.

## Known risks to verify first

1. `application.properties` was observed importing `application-supabase.properties` unconditionally. Confirm this still exists and correct profile behavior.
2. The Supabase properties file was observed using the misspelled variable `SUPABASE_SOTRAGE_URL`. Confirm and correct it.
3. The `User` entity was observed defaulting `isActive` to `false`. Confirm provisioning activates users through a controlled workflow.
4. `CurrentUserService` derives a UUID from the JWT principal name. Verify the converter always sets the principal name to the application user UUID.
5. Redis is present in Compose, but the reviewed Maven dependencies did not clearly show a Redis starter. Decide whether Redis is required and add it only with a defined use case.
6. The API contract and controllers had route and identifier mismatches.
7. Older documentation described older Spring Boot versions and earlier project states.

## Domain decisions required before commerce implementation

Agree on:

- Whether product variants are mandatory or optional.
- Whether stock is tracked per product, per variant, or both.
- Whether stock reservation is stored separately from on-hand stock.
- How long unpaid KHQR orders remain pending.
- Which event marks payment as confirmed.
- Whether an order can be split across couriers.
- Which roles can perform each order state transition.
- Which delivery location is authoritative: address snapshot or live customer profile.
- Currency and rounding policy.

Reflect these decisions in migrations, API contracts, and tests.
