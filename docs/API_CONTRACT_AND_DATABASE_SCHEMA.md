# MA E-Commerce: REST API Contract & OpenAPI Specification
**Standard**: OpenAPI 3.0 / RESTful JSON  
**Target Clients**: Flutter Mobile App, React 19 (TSX) Admin Dashboard  
**Authoritative DDL Source**: [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md)

> [!NOTE]
> All underlying database tables, spatial types, and constraints are defined in **[`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md)**.  
> This document specifies the HTTP REST API contracts, JSON request/response formats, query parameters, status codes, and error models.

---

## 1. Global API Conventions

- **Base URL**: `https://api.yourdomain.com/api/v1` (or `http://localhost:8080/api/v1` locally)
- **Authentication**: Bearer JWT issued by Supabase Auth (`Authorization: Bearer <SUPABASE_JWT>`).
- **Content-Type**: `application/json`
- **Error Response Standard**: RFC 7807 (`ProblemDetail`)
```json
{
  "type": "https://api.yourdomain.com/errors/insufficient-stock",
  "title": "Insufficient Stock",
  "status": 409,
  "detail": "Requested quantity (2) exceeds available stock (0) for variant MA-COAT-NOIR-M",
  "instance": "/api/v1/checkout/place-order",
  "timestamp": "2026-11-05T15:00:00Z"
}
```

---

## 2. Customer API Endpoints (`/api/v1/*`)

### 2.1 Taxonomy & Navigation

#### `GET /api/v1/departments`
Returns all active departments with their category hierarchy (matches Flutter `DepartmentTaxonomy`).
- **Auth**: Public
- **Response `200 OK`**:
```json
[
  {
    "id": "a1b2c3d4-e5f6-4a5b-8c9d-0e1f2a3b4c5d",
    "slug": "women",
    "name": "Women",
    "displayOrder": 1,
    "categories": [
      {
        "id": "b2c3d4e5-f6a7-4b5c-9d0e-1f2a3b4c5d6e",
        "slug": "clothing",
        "name": "Clothing",
        "imageUrl": "https://cdn.domain.com/categories/women_clothing.webp",
        "subcategories": [
          {
            "id": "c3d4e5f6-a7b8-4c5d-0e1f-2a3b4c5d6e7f",
            "slug": "coats-trench",
            "name": "Coats & Trench"
          }
        ]
      }
    ]
  }
]
```

---

### 2.2 Product Catalog

#### `GET /api/v1/catalog/products`
Paginated, multi-facet product listing with fuzzy trigram search.
- **Auth**: Public
- **Query Parameters**:
  - `department`: `women` | `men` | `kids` | `accessories` (optional)
  - `category`: Category slug (optional)
  - `subcategory`: Subcategory slug (optional)
  - `query`: Fuzzy text query (optional, e.g. `cashmere coat`)
  - `isFeatured`: `true` | `false` (optional)
  - `isNew`: `true` | `false` (optional)
  - `page`: Zero-based page index (default: `0`)
  - `size`: Page size (default: `20`)
  - `sort`: `price,asc` | `price,desc` | `rating,desc` | `createdAt,desc`
- **Response `200 OK`**:
```json
{
  "content": [
    {
      "id": 101,
      "uuidId": "f47ac10b-58cc-4372-a567-0e02b2c3d479",
      "title": "Minimalist Cashmere Overcoat",
      "brand": "MA Atelier",
      "department": "women",
      "category": "clothing",
      "subcategory": "coats-trench",
      "description": "Double-breasted Italian virgin wool and cashmere blend.",
      "material": "90% Virgin Wool, 10% Cashmere",
      "care": "Dry Clean Only",
      "price": 380.00,
      "originalPrice": 450.00,
      "discountPercent": 15,
      "rating": 4.9,
      "reviewCount": 38,
      "isNew": true,
      "isFeatured": true,
      "colors": [
        { "name": "Noir", "hex": "#111111" },
        { "name": "Oatmeal", "hex": "#D8CAB8" }
      ],
      "sizes": ["XS", "S", "M", "L", "XL"],
      "images": [
        "https://cdn.domain.com/products/coat_front.webp",
        "https://cdn.domain.com/products/coat_back.webp"
      ],
      "variants": [
        {
          "id": "e2f3a4b5-c6d7-4e8f-9a0b-1c2d3e4f5a6b",
          "sku": "MA-COAT-NOIR-M",
          "colorName": "Noir",
          "colorHex": "#111111",
          "size": "M",
          "stockQuantity": 12,
          "price": 380.00
        }
      ]
    }
  ],
  "totalElements": 85,
  "totalPages": 5,
  "currentPage": 0,
  "pageSize": 20
}
```

#### `GET /api/v1/catalog/products/{id}`
Returns full product detail by integer ID or UUID.
- **Auth**: Public

---

### 2.3 Shopping Bag (Cart)

#### `GET /api/v1/cart`
Returns the authenticated customer's current shopping bag. Prices and stock availability are resolved dynamically from current product data.
- **Auth**: Required (`ROLE_CUSTOMER`)
- **Response `200 OK`**:
```json
{
  "items": [
    {
      "id": "d1e2f3a4-b5c6-4d7e-8f9a-0b1c2d3e4f5a",
      "variantId": "e2f3a4b5-c6d7-4e8f-9a0b-1c2d3e4f5a6b",
      "productId": 101,
      "title": "Minimalist Cashmere Overcoat",
      "brand": "MA Atelier",
      "color": "Noir",
      "colorHex": "#111111",
      "size": "M",
      "price": 380.00,
      "originalPrice": 450.00,
      "quantity": 1,
      "stockAvailable": 12,
      "imageUrl": "https://cdn.domain.com/products/coat_front.webp",
      "isSelected": true
    }
  ],
  "subtotal": 380.00,
  "estimatedShipping": 15.00,
  "itemCount": 1
}
```

#### `POST /api/v1/cart/items`
Adds an item to the shopping bag.
- **Auth**: Required
- **Request Body**:
```json
{
  "variantId": "e2f3a4b5-c6d7-4e8f-9a0b-1c2d3e4f5a6b",
  "quantity": 1
}
```

#### `PATCH /api/v1/cart/items/{id}`
Updates quantity or selected toggle.
- **Request Body**:
```json
{
  "quantity": 2,
  "isSelected": true
}
```

#### `DELETE /api/v1/cart/items/{id}`
Removes an item from the bag.

---

### 2.4 Checkout & Orders

#### `POST /api/v1/checkout/preview`
Pre-calculates totals, validates promotions, and checks stock availability before payment.
- **Auth**: Required
- **Request Body**:
```json
{
  "shippingAddressId": "b3e051c2-613d-4c31-97b5-24b953d6ebef",
  "couponCode": "WELCOME10"
}
```
- **Response `200 OK`**:
```json
{
  "subtotal": 380.00,
  "shippingFee": 0.00,
  "discountAmount": 38.00,
  "totalAmount": 342.00,
  "couponValid": true,
  "appliedCoupon": "WELCOME10",
  "stockAvailable": true
}
```

#### `POST /api/v1/checkout/place-order`
Initiates atomic order placement with pessimistic stock reservation and generates a dynamic Bakong KHQR code.
- **Auth**: Required
- **Request Body**:
```json
{
  "shippingAddressId": "b3e051c2-613d-4c31-97b5-24b953d6ebef",
  "couponCode": "WELCOME10",
  "paymentMethod": "BAKONG_KHQR",
  "currency": "USD",
  "notes": "Please call before arrival"
}
```
- **Response `201 Created`**:
```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "orderNumber": "MA-20261105-0812",
  "status": "PAYMENT_PENDING",
  "paymentMethod": "BAKONG_KHQR",
  "currency": "USD",
  "exchangeRate": 4100.00,
  "subtotal": 380.00,
  "discountAmount": 38.00,
  "shippingFee": 0.00,
  "totalAmount": 342.00,
  "totalAmountKhr": 1402200,
  "khqr": {
    "qrString": "00020101021229380016bakong@nbc.gov.kh5204599953038405406342.005802KH5910MA ATELIER6010PHNOM PENH62200116MA-20261105-08126304E1F4",
    "md5": "e5c6a8f4b23d917f0a823c14a51e6b8c",
    "deepLink": "bakong://pay?qr=00020101021229380016...",
    "expiresAt": "2026-11-05T15:35:00Z"
  },
  "realtimeChannel": "order:3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "createdAt": "2026-11-05T15:30:00Z"
}
```

#### `GET /api/v1/orders/{orderId}/check-payment`
Polls Bakong transaction status directly by order MD5 hash.
- **Auth**: Required
- **Response `200 OK`**:
```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "PAID",
  "isPaid": true,
  "paidAt": "2026-11-05T15:31:12Z",
  "transactionHash": "0x7f83b1657ff1fc53b92dc18148a1d65dfc2d4b1fa3d677284addd200126d9069"
}
```

#### `POST /api/v1/test/simulate-bakong-payment/{orderId}`
**University Demo Helper**: Simulates a successful Bakong KHQR customer scan and payment confirmation. Updates the order to `PAID` and triggers a Supabase Realtime broadcast.
- **Auth**: Public or Admin (Demo mode only)
- **Response `200 OK`**:
```json
{
  "message": "Payment simulation successful. Realtime broadcast emitted.",
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "status": "PAID"
}
```

#### `GET /api/v1/orders/{orderId}/tracking`
Fetches live tracking telemetry, warehouse pickup coordinates, customer destination, assigned courier profile, and polyline route.
- **Auth**: Required (Owner or Assigned Courier or Admin)
- **Response `200 OK`**:
```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "orderNumber": "MA-20261105-0812",
  "status": "OUT_FOR_DELIVERY",
  "warehouse": {
    "name": "MA Central Atelier",
    "latitude": 11.5524,
    "longitude": 104.9211
  },
  "destination": {
    "recipientName": "Sophea Chan",
    "phone": "+855 12 987 654",
    "street": "Villa 42, Norodom Blvd",
    "city": "Phnom Penh",
    "latitude": 11.5589,
    "longitude": 104.9312
  },
  "courier": {
    "id": "7d9b9a22-3849-491a-912a-89a194bcba12",
    "fullName": "Sophat K.",
    "phoneNumber": "+855 12 345 678",
    "vehicleType": "Motorcycle",
    "plateNumber": "1BC-4921",
    "rating": 4.9
  },
  "telemetry": {
    "realtimeChannel": "tracking:order:3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "currentBearing": 142.5,
    "currentSpeed": 24.8,
    "estimatedRemainingMinutes": 8
  },
  "routePolyline": "ihfiAgoxsP_f@b@wI`De@l@kAn@q@..."
}
```

---

## 3. Courier API Endpoints (`/api/v1/courier/*`)

Protected by `@PreAuthorize("hasRole('COURIER')")`.

#### `GET /api/v1/courier/deliveries/available`
Finds orders in status `READY_FOR_PICKUP` within a radius of the courier's current GPS coordinates (computed via PostGIS `ST_DWithin`).
- **Query Parameters**: `lat`, `lng`, `radiusMeters` (default: 5000)

#### `POST /api/v1/courier/orders/{orderId}/claim`
Claims an order for delivery. Transitions status from `READY_FOR_PICKUP` to `DISPATCHED`.

#### `POST /api/v1/courier/orders/{orderId}/status`
Updates order delivery milestone:
- **Request Body**:
```json
{
  "status": "OUT_FOR_DELIVERY"
}
```

#### `POST /api/v1/courier/location-checkpoint`
Persists a 30-second audit breadcrumb into `delivery_tracking_logs`.
- **Request Body**:
```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "latitude": 11.556421,
  "longitude": 104.928214,
  "bearing": 142.5,
  "speed": 24.8,
  "accuracy": 4.2
}
```

---

## 4. Admin API Endpoints (`/api/v1/admin/*`)

Protected by `@PreAuthorize("hasRole('ADMIN')")`.

#### `GET /api/v1/admin/dashboard/kpi`
Returns store KPIs, revenue trends, active delivery counts, and low-stock alerts.
- **Response `200 OK`**:
```json
{
  "totalRevenue": 148520.00,
  "revenueGrowthPercent": 14.2,
  "activeOrders": 32,
  "activeCouriersOnRoad": 9,
  "lowStockAlertCount": 4
}
```

#### `POST /api/v1/admin/orders/{orderId}/assign-courier`
Manually dispatches an order to a courier.
- **Request Body**:
```json
{
  "courierId": "7d9b9a22-3849-491a-912a-89a194bcba12"
}
```

#### `PATCH /api/v1/admin/products/variants/{variantId}/stock`
Adjusts stock quantity directly from the React admin stock matrix.
- **Request Body**:
```json
{
  "stockQuantity": 25
}
```
