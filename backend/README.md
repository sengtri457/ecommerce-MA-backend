# MA E-Commerce — Backend

**A modular monolithic REST API for the MA E-Commerce platform.**

Built with Java 21 and Spring Boot 4.1.2, using PostgreSQL as the primary database. The project follows Modular Monolith and Layered Architecture principles, with a focus on maintainability, security, and future scalability.

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.2-6DB33F?logo=springboot)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql)
![Maven](https://img.shields.io/badge/Maven-Build-C71A36?logo=apachemaven)
![Architecture](https://img.shields.io/badge/Architecture-Modular%20Monolith-blue)

---

## Overview

MA E-Commerce Backend is the backend service for the MA E-Commerce platform. It provides RESTful APIs for the frontend application and administration dashboard.

The project uses a **Modular Monolith Architecture**, organizing business features into independent modules while keeping everything inside a single Spring Boot application and deployment.

The architecture aims to:

- Maintain clear separation of concerns.
- Keep business modules organized and maintainable.
- Reduce unnecessary dependencies between modules.
- Support future expansion without introducing microservice complexity.
- Prepare the application for integration with Supabase services.

## Technology Stack

| Technology | Purpose | Status |
|---|---|---|
| Java 21 | Programming language | In use |
| Spring Boot 4.1.2 | Backend framework | In use |
| Spring Web MVC | REST API development | In use |
| Spring Security | Authentication and authorization | Configured |
| Spring Data JPA | Database access | Configured |
| Hibernate | ORM | Configured |
| PostgreSQL 16 | Relational database | In use |
| Docker | Local database containerization | In use |
| Flyway | Database migration and versioning | Configured |
| Maven | Dependency and build management | In use |
| Lombok | Reduce Java boilerplate | Configured |
| Springdoc OpenAPI | OpenAPI specification generation | Configured |
| Scalar | Interactive API documentation | Configured |
| Spring Boot Actuator | Application monitoring | Configured |
| MapStruct | Compile-time DTO mapping | In use |
| Supabase Auth | Authentication and identity provider | Configured (`supabase` profile) |
| Supabase Storage | Product media upload and deletion | In use |
| Supabase Realtime | Real-time communication | Planned |
| PostGIS | Geospatial operations | Configured (Flyway + Hibernate Spatial) |
| Bakong KHQR | Cambodian payment integration | Planned |

## Architecture

The application follows a **Modular Monolith with Layered Architecture**.

Each business module will own its controllers, DTOs, entities, repositories, services, mappers, and enums where applicable.

### Project Structure

```text
backend/
│
├── src/
│   ├── main/
│   │   ├── java/com/ma/backend/
│   │   │   │
│   │   │   ├── config/
│   │   │   │   ├── CorsConfig.java
│   │   │   │   ├── OpenApiConfig.java
│   │   │   │   └── SecurityConfig.java
│   │   │   │
│   │   │   ├── common/
│   │   │   │   ├── exception/
│   │   │   │   ├── response/
│   │   │   │   └── util/
│   │   │   │
│   │   │   ├── security/
│   │   │   │   ├── DevUserConfig.java
│   │   │   │   ├── handler/
│   │   │   │   │   ├── AuthenticationEntryPointHandler.java
│   │   │   │   │   └── CustomAccessDeniedHandler.java
│   │   │   │   └── jwt/
│   │   │   │
│   │   │   ├── modules/
│   │   │   │   ├── address/
│   │   │   │   ├── catalog/
│   │   │   │   ├── cart/
│   │   │   │   ├── wishlist/
│   │   │   │   ├── promotion/
│   │   │   │   ├── order/
│   │   │   │   ├── payment/
│   │   │   │   ├── delivery/
│   │   │   │   ├── review/
│   │   │   │   └── cms/
│   │   │   │
│   │   │   └── BackendApplication.java
│   │   │
│   │   └── resources/
│   │       ├── application.properties
│   │       └── db/
│   │           └── migration/
│   │
│   └── test/
│
├── pom.xml
├── mvnw
├── mvnw.cmd
└── README.md
```

*The structure shows the current shared infrastructure and planned business modules. Module directories will be implemented incrementally.*

### Architectural Principles

- **Modular Design:** Each module manages its own business functionality.
- **Layered Architecture:** Separates controllers, services, repositories, and entities.
- **DTO Pattern:** Separates API request/response models from database entities.
- **MapStruct:** Intended for compile-time mapping between entities and DTOs.
- **UUID Identity:** Uses UUID as the primary identifier for database tables.
- **Separation of Concerns:** Keeps global configuration in `config`, shared components in `common`, and authentication-related components in `security`.
- **Single Deployment:** All modules run within one Spring Boot application.
- **Database Versioning:** Uses Flyway to manage schema changes.

## Planned Business Modules

| Module | Responsibilities |
|---|---|
| Address | Customer address management |
| Catalog | Departments, categories, products, and variants |
| Cart | Shopping cart management |
| Wishlist | Favorite products |
| Promotion | Discounts and promotional campaigns |
| Order | Order creation and processing |
| Payment | Bakong KHQR payment integration |
| Delivery | Delivery management and tracking |
| Review | Product reviews and ratings |
| CMS | Homepage banners and content management |

## Database

PostgreSQL 16 is the primary relational database. During local development, PostgreSQL runs inside a Docker container.

### Database Configuration

| Setting | Value |
|---|---|
| Database | `ma_ecommerce_db` |
| Host | `localhost` |
| Host port | `5432` |
| Container port | `5432` |
| Database type | PostgreSQL (PostGIS 16-3.4) |
| Primary key strategy | UUID |
| Migration tool | Flyway |

> The host port must match your Docker Compose mapping (`DB_PORT`) and JDBC URL (`DB_URL`).

### Database Migrations

Flyway manages database schema changes through versioned SQL migration files.

Migration directory:

```text
src/main/resources/db/migration/
```

Example migration structure:

```text
db/migration/
├── V1__create_users_table.sql
├── V2__create_addresses_table.sql
├── V3__create_categories_table.sql
└── V4__create_products_table.sql
```

Hibernate should use:

```properties
spring.jpa.hibernate.ddl-auto=validate
```

This validates entity mappings against the database schema without automatically modifying database tables.

## Getting Started

### Prerequisites

Make sure you have installed:

- Java 21 or later.
- Docker Desktop.
- PostgreSQL 16 (running through Docker).
- IntelliJ IDEA or another Java IDE.
- Git.

Maven is available through the included Maven Wrapper.

### 1. Clone the Repository

```bash
git clone <repository-url>
cd backend
```

### 2. Start Local Infrastructure (Docker Compose)

From the repository root, start PostgreSQL (PostGIS) and Redis:

```bash
docker compose up -d
```

Docker Compose automatically initializes the `ma_ecommerce_db` database and maps port `5432`.

### 3. Configure Environment Variables

Local development uses safe defaults out of the box. Copy `.env.example` to `.env` if you need custom values or want to run the `supabase` profile:

| Variable | Description | Default / Example |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | Active profile (`local`, `test`, `supabase`) | `local` |
| `DB_URL` | Local PostgreSQL JDBC URL | `jdbc:postgresql://localhost:5432/ma_ecommerce_db` |
| `DB_USERNAME` | Local PostgreSQL username | `ma_admin` |
| `DB_PASSWORD` | Local PostgreSQL password (dev-only default) | `ma_secret_password_2026` |
| `DB_NAME` | Local PostgreSQL database name | `ma_ecommerce_db` |
| `DB_PORT` | Local PostgreSQL host port | `5432` |

Never commit `.env`, production credentials, or Supabase secrets to Git.

### 4. Run the Application

On Windows (local profile):

```powershell
.\mvnw.cmd spring-boot:run
```

On Linux or macOS (local profile):

```bash
./mvnw spring-boot:run
```

To run against Supabase (`application-supabase.properties`), set `SUPABASE_PROJECT_REF`, `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `SUPABASE_DB_HOST`, `SUPABASE_DB_USER`, and `SUPABASE_DB_PASSWORD`, then run:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=supabase
```

The application runs at:

```text
http://localhost:8080
```

The port can be changed through the Spring Boot application configuration.

### 5. Seed Sample Catalog Data (Optional, Local/Dev)

After running the application at least once (so Flyway applies all schema migrations), populate realistic departments, categories, subcategories, 12 sample products with images and variants, active hero banners, and promo codes (`FIRST20`, `VIP10`) against Docker PostgreSQL from the repository root:

```powershell
.\backend\scripts\seed-dev-catalog.ps1
```

## API Documentation

The project uses **Scalar** as its interactive API documentation interface, powered by Springdoc OpenAPI. For Flutter mobile client setup, DTO mappings, Bakong KHQR polling, estimated ship dates, and refund policy integration, see [`docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md`](../docs/FLUTTER_MOBILE_INTEGRATION_GUIDE.md).

Once the application is running, access:

| Resource | URL |
|---|---|
| Scalar API Documentation | http://localhost:8080/scalar |
| OpenAPI JSON | http://localhost:8080/v3/api-docs |
| OpenAPI YAML | http://localhost:8080/v3/api-docs.yaml |
| Application Health | http://localhost:8080/actuator/health (when Actuator is enabled) |

API endpoints can be documented using OpenAPI annotations.

## Security

The project uses Spring Security to protect REST API endpoints.

### Current Development Authentication

During the initial development phase, the application uses:

- HTTP Basic Authentication.
- In-memory development users.
- BCrypt password encoding.
- Stateless session management.
- Custom authentication entry point for HTTP 401 responses.
- Custom access-denied handler for HTTP 403 responses.
- CORS configuration for frontend access.

Development users are configured through application properties or environment variables. They are temporary testing identities and are not stored in PostgreSQL or Supabase.

### Authorization

The application enables method-level security through `@EnableMethodSecurity`.

Role-based access can be applied using `@PreAuthorize`, for example:

```java
@PreAuthorize("hasRole('ADMIN')")
@DeleteMapping("/{id}")
public void deleteProduct(@PathVariable UUID id) {
    // Delete product
}
```

The initial development roles are:

| Role | Responsibility |
|---|---|
| ADMIN | Administrative operations |
| STAFF | Product and order management |
| CUSTOMER | Customer-facing operations |

Role policies and ownership checks will be implemented as the business modules are developed.

### Future Production Authentication

The planned production authentication flow uses:

- Supabase Auth for user authentication and identity.
- Spring Security OAuth2 Resource Server for JWT validation.
- Role-Based Access Control (RBAC) for authorization.
- Trusted role information managed on the server side.

The temporary HTTP Basic development authentication will be replaced with JWT-based authentication when Supabase integration begins.

## External Integrations

| Integration | Purpose | Status |
|---|---|---|
| Supabase Auth | User authentication and identity | Planned |
| Supabase Realtime | Real-time application events | Planned |
| Bakong KHQR | Cambodian payment processing | Planned |
| PostGIS | Geospatial queries and location-based features | Planned |

## Development Guidelines

To maintain consistency throughout the project:

1. Keep business logic inside service classes.
2. Keep database operations inside repository classes.
3. Use DTOs for API requests and responses.
4. Use MapStruct for entity-to-DTO and DTO-to-entity mapping when integrated.
5. Use UUID for entity identifiers.
6. Store enums inside their owning modules.
7. Use `EnumType.STRING` for JPA enum persistence.
8. Keep global application configurations inside `config`.
9. Keep shared response, exception, and utility components inside `common`.
10. Keep authentication and authorization components inside `security`.
11. Document REST endpoints using OpenAPI annotations.
12. Manage database schema changes through Flyway migrations.
13. Avoid placing business logic inside controllers.
14. Keep module dependencies explicit and minimize coupling between modules.
15. Never expose internal exception details or sensitive information in API responses.

## Development Status

The project is currently in its initial infrastructure and security setup phase.

| Component | Status |
|---|---|
| Spring Boot project setup | Completed |
| PostgreSQL Docker setup | Completed |
| Application configuration & profiles | Completed |
| Flyway integration (`V1`–`V1_3`) | Completed |
| CORS configuration | Configured |
| Scalar API documentation | Configured |
| Spring Security configuration | Configured |
| Development HTTP Basic & Supabase JWT auth | Configured |
| Custom 401 and 403 handlers | Configured |
| Method-level security | Enabled |
| User provisioning & profile/admin lifecycle | Completed |
| Address module | Completed |
| Product catalog & admin media/variants | Completed |
| MapStruct integration | In use |
| Cart and wishlist | Pending (`ECOM-005`) |
| Order management | Pending (`ECOM-008`) |
| Bakong KHQR integration | Pending (`ECOM-009`) |
| Delivery tracking | Pending (`ECOM-011`–`ECOM-013`) |

## License

This project is developed for the MA E-Commerce platform.

License details will be added later.