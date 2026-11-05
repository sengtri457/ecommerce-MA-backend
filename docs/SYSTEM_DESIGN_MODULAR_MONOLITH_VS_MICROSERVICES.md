# MA E-Commerce: System Design Analysis
## Architecture Decision: Modular Monolith vs. Microservices

---

## 1. Executive Recommendation: **Modular Monolith (Spring Modulith)**

For the MA E-Commerce platform, the optimal system design is a **Modular Monolith (Domain-Driven Modulith)** running on Spring Boot 3.x, backed by **Supabase** for decoupled Auth & Real-Time WebSockets.

> [!IMPORTANT]
> **Key Architecture Insight:**
> You have **already separated the two most operationally demanding concerns**:
> - **Authentication & Identity** is separated into **Supabase Auth**.
> - **High-throughput Real-Time Map Telemetry** is separated into **Supabase Realtime WebSockets**.
>
> Splitting the remaining business logic (Products, Orders, Cart, Dispatch) into separate microservices at this stage would introduce massive overhead, distributed transaction failures, and DevOps latency without any performance gain.

---

## 2. In-Depth Architectural Comparison

| Dimension | Pure Microservices | Traditional Monolith | **Modular Monolith (Recommended)** |
| :--- | :--- | :--- | :--- |
| **Deployment Units** | 5–8 separate containers + API Gateway + Service Registry | 1 monolithic container | **1 clean Spring Boot container** |
| **Database Consistency** | Eventual consistency; requires distributed Sagas, Kafka/RabbitMQ | ACID single DB; risk of tangled schemas | **ACID single PostgreSQL; strict domain schema boundaries** |
| **Inventory & Checkout** | High risk of double-selling; complex two-phase commit | Simple ACID transaction | **100% ACID atomic transactions with pessimistic locks** |
| **DevOps & Infrastructure** | Kubernetes, Istio, Docker Swarm, Distributed tracing (Zipkin) | Single server | **Single Docker Compose / Fly.io / AWS ECS container** |
| **Network Latency** | High internal HTTP/gRPC overhead between services | Zero network latency (in-memory method calls) | **Zero network latency (in-memory method calls & domain events)** |
| **Team Velocity** | Slow initial velocity; heavy coordination | Fast initially, degrades as code grows spaghetti | **Fast initial & sustained velocity; boundaries enforced by code** |
| **Path to Microservices** | N/A (Already microservices) | Extremely difficult to decouple later | **Trivial: each module is already isolated and ready to split** |

---

## 3. The Recommended Modular Monolith Blueprint

```mermaid
flowchart TD
    subgraph Clients ["Client Layer"]
        Flutter["Flutter Mobile (Customer & Courier)"]
        ReactAdmin["React 19 (TSX) Admin Dashboard"]
    end

    subgraph ServerlessHub ["Decoupled Cloud Services (Supabase)"]
        SupaAuth["Supabase Auth (OIDC / OAuth / JWT)"]
        SupaRT["Supabase Realtime (WebSocket Broadcast)"]
        SupaStorage["Supabase Storage (CDN S3)"]
    end

    subgraph SpringModulith ["Spring Boot 3.x Core Engine (Modular Monolith)"]
        Gateway["Spring Security Gateway (JWT Claim Validation)"]
        
        subgraph ModuleCatalog ["📦 module: catalog"]
            CatService["Product & Variant Service"]
            CatRepo["ProductRepository"]
        end
        
        subgraph ModuleOrder ["📦 module: order"]
            OrderService["Checkout & Order State Machine"]
            OrderRepo["OrderRepository"]
        end
        
        subgraph ModuleCart ["📦 module: cart"]
            CartService["Shopping Bag Sync Service"]
        end
        
        subgraph ModuleDispatch ["📦 module: dispatch"]
            DispatchService["Courier & PostGIS Geo Service"]
        end
        
        subgraph ModulePayment ["📦 module: payment"]
            PaymentService["Stripe / Gateway Webhook Processor"]
        end
    end

    subgraph DataTier ["Persistence Tier"]
        Postgres[("PostgreSQL 16 + PostGIS")]
        Redis[("Redis (Hot Cache)")]
    end

    %% Client communication
    Flutter -->|Auth| SupaAuth
    ReactAdmin -->|Auth| SupaAuth
    Flutter -->|Live GPS Telemetry| SupaRT
    ReactAdmin -->|Listen Live Telemetry| SupaRT
    
    Flutter -->|REST with Bearer JWT| Gateway
    ReactAdmin -->|Admin REST with Bearer JWT| Gateway
    
    %% Gateway to Modules
    Gateway --> ModuleCatalog & ModuleOrder & ModuleCart & ModuleDispatch & ModulePayment

    %% In-Memory Domain Events between modules
    ModuleOrder -.->|Domain Event: OrderPaidEvent| ModuleDispatch
    ModuleOrder -.->|In-Memory Call: DeductStock| ModuleCatalog
    
    %% Persistence
    ModuleCatalog & ModuleOrder & ModuleCart & ModuleDispatch & ModulePayment --> Postgres
    ModuleCatalog --> Redis
```

---

## 4. Why Modular Monolith Wins for MA E-Commerce

### 1. Flash Sales & Atomic Inventory Locks
In luxury fashion, limited stock (e.g. 10 pairs of limited-edition boots) causes race conditions.
- **In Microservices**: Order Service must call Catalog Service over HTTP/gRPC. If Catalog locks the item, but Order fails to charge the card, you need a compensating transaction (Saga). If network drops midway, stock is stuck or double-sold.
- **In Modular Monolith**: `OrderService` and `ProductVariantRepository` run inside the **same database transaction** (`@Transactional`). If payment or validation fails, PostgreSQL automatically rolls back in 1 millisecond with zero orphaned state.

### 2. High-Performance In-Memory Inter-Module Events
Modules communicate via Spring Application Events (`ApplicationEventPublisher`):
```java
// Inside OrderModule
@Transactional
public Order createOrder(...) {
    // 1. Process order & save to DB
    Order order = orderRepo.save(...);
    
    // 2. Publish in-memory event (zero HTTP latency)
    eventPublisher.publishEvent(new OrderCreatedEvent(order.getId(), order.getCustomerId()));
    return order;
}

// Inside DispatchModule
@Async
@EventListener
public void onOrderPaid(OrderPaidEvent event) {
    // Automatically match nearest courier using PostGIS without network roundtrips
    dispatchService.assignNearestCourier(event.getOrderId());
}
```

### 3. Enforcing Module Boundaries with Spring Modulith
Spring Modulith provides automated architectural unit tests that fail the build if one module tries to illegitimately access internal classes of another module:
```java
@ApplicationModuleTest
class ArchitectureVerificationTests {

    @Test
    void verifyModularStructure() {
        ApplicationModules.of(MaApplication.class).verify();
    }
}
```

---

## 5. Future Evolution: When to Break Out a Microservice?

You only extract a module into an independent microservice when:
1. **Unequal Scaling**: The `Dispatch / Courier Telemetry` service receives 50x more read/write throughput than the `Catalog` service.
2. **Independent Deployments**: A dedicated team of 5+ engineers is working solely on the Courier/Fulfillment algorithms and needs to deploy 10 times a day without touching the rest of the store.

Because the code is already organized into isolated modules, extracting `module-dispatch` into a standalone microservice later takes **hours, not months**.
