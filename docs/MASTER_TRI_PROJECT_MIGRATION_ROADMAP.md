# Master Tri-Project Migration Roadmap & System Architecture

**Ecosystem Components**:
1. **Mobile Frontend**: [`ecormmerce_ma`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma) (Flutter Mobile App)
2. **Admin Frontend**: [`ecommerce-MA-admin-portal`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal) (Angular 21 Admin Portal)
3. **Core Backend**: [`ecommerce-MA-backend`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend) (Spring Boot 3.x + PostgreSQL/PostGIS + Supabase)

---

## 1. System Vision & Complete Workflow

```mermaid
sequenceDiagram
    autonumber
    actor Customer as Customer (Flutter Mobile)
    actor Merchant as Store Admin (Angular Portal)
    actor Courier as Delivery Courier
    participant Spring as Spring Boot Core Backend
    participant SupaAuth as Supabase Auth (JWT)
    participant SupaRT as Supabase Realtime (WebSockets)
    participant DB as PostgreSQL 16 + PostGIS

    %% Auth Phase
    Customer->>SupaAuth: Sign in (Email/OTP)
    SupaAuth-->>Customer: Return Bearer JWT (role: ROLE_CUSTOMER)
    Merchant->>SupaAuth: Sign in (Admin Credentials)
    SupaAuth-->>Merchant: Return Bearer JWT (role: ROLE_ADMIN)

    %% Shopping & Stock Check
    Customer->>Spring: Add to Bag (variantId: UUID)
    Customer->>Spring: Checkout Preview (GET totals, discount, address)
    Customer->>Spring: Place Order (BAKONG_KHQR)
    Spring->>DB: Pessimistic Lock on product_variants (Deduct Stock)
    Spring->>DB: Create order in status PAYMENT_PENDING
    Spring-->>Customer: Return Bakong KHQR String & MD5

    %% Payment Verification
    Customer->>Customer: Scans KHQR via Banking App
    Customer->>Spring: Poll check-payment OR receive Supabase RT event
    Spring->>DB: Update order to PAID
    Spring-->>SupaRT: Broadcast 'order:PAID'

    %% Fulfillment in Admin Portal
    Merchant->>Spring: GET /admin/orders (See new PAID order)
    Merchant->>Spring: Transition to PROCESSING -> READY_FOR_PICKUP
    Merchant->>Spring: Query closest couriers (PostGIS ST_DWithin)
    Spring->>DB: Find nearest couriers on active shift
    Merchant->>Spring: Assign Courier -> DISPATCHED

    %% Dispatch & Live Tracking
    Courier->>Spring: Mark OUT_FOR_DELIVERY
    Courier->>SupaRT: Broadcast live GPS coordinates (lat, lng, bearing)
    SupaRT-->>Customer: Live vehicle movement on Mobile Tracking Map
    SupaRT-->>Merchant: Live courier marker on Admin Dispatch Map
    Courier->>Spring: Mark DELIVERED
    Spring->>DB: Final status DELIVERED & audit trail saved
```

---

## 2. Directory Reference to Migration Documents

Detailed, project-specific migration guides have been generated directly within each project's documentation folder:

| Document | Location | Focus Area |
| :--- | :--- | :--- |
| **Mobile Gap & Migration Guide** | [`ecormmerce_ma/docs/MOBILE_GAP_AND_MIGRATION_GUIDE.md`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/docs/MOBILE_GAP_AND_MIGRATION_GUIDE.md) | Incomplete checkout/Bakong KHQR screens, map tracking, `CartItem` variant ID migration, `UserAddress` consolidation, `Dio` network client |
| **Admin Portal Gap & Migration Guide** | [`ecommerce-MA-admin-portal/docs/ADMIN_PORTAL_GAP_AND_MIGRATION_GUIDE.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-admin-portal/docs/ADMIN_PORTAL_GAP_AND_MIGRATION_GUIDE.md) | Order status enum alignment (9 states), 3-tier taxonomy hierarchy in product editor, endpoint harmonization, switching from `MockDbService` to live REST |
| **Unified Backend Guide** | [`ecommerce-MA-backend/docs/BACKEND_SCAFFOLDING_AND_UNIFIED_API_GUIDE.md`](file:///d:/Sv23/Flutter/MA/ecommerce-MA-backend/docs/BACKEND_SCAFFOLDING_AND_UNIFIED_API_GUIDE.md) | Spring Boot 3.x scaffolding, Docker Compose with PostGIS & Redis, Flyway migration, dual ID bridge (`SERIAL` vs `UUID`), pessimistic stock locks |

---

## 3. Phased Execution Roadmap

```
PHASE 1: BACKEND SCAFFOLDING & DATABASE PROVISIONING
├── Run docker-compose.yml (PostGIS 16 + Redis)
├── Execute Flyway canonical schema (20 tables)
└── Bootstrap Spring Boot 3.3+ with Supabase JWT converter

PHASE 2: SHARED TAXONOMY & CATALOG CONVERGENCE
├── Spring Boot /departments & /catalog/products endpoints
├── Flutter mobile reads live catalog from Spring Boot
└── Admin Portal Product Editor uses 3-tier taxonomy dropdown

PHASE 3: CART, CHECKOUT & BAKONG KHQR ENGINE
├── Refactor Flutter CartItem to store variantId (UUID)
├── Implement Spring Boot pessimistic stock deduction
├── Implement Flutter CheckoutScreen & KhqrPaymentScreen
└── Test Bakong payment simulation & Supabase broadcast

PHASE 4: FULFILLMENT PIPELINE & DISPATCH MAP
├── Align Admin Portal OrderStatus with all 9 canonical states
├── Implement PostGIS nearest-courier discovery API
├── Connect Admin Dispatch Map to live courier coordinates
└── Implement Flutter OrderTrackingScreen for customer live delivery map

PHASE 5: PRODUCTION HARDENING & DEPLOYMENT
├── Switch Admin Portal useMockData to false
├── Remove Flutter MockDataService and replace with Dio repositories
└── Configure production environment secrets and SSL
```
