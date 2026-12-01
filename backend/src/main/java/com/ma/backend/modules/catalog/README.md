# Catalog Module — Controller API Documentation

Comprehensive reference for all REST endpoints exposed by the **Catalog Module** (`com.ma.backend.modules.catalog`), including authentication requirements, request/response schemas, validation rules, and usage notes.

---

## Table of Contents

1. [Overview & Controllers](#1-overview--controllers)
2. [Authentication & Authorization](#2-authentication--authorization)
3. [Common Response Envelopes & Pagination](#3-common-response-envelopes--pagination)
4. [Admin Catalog Controller (`/api/v1/admin`)](#4-admin-catalog-controller-apiv1admin)
   - [Departments](#41-departments)
   - [Categories](#42-categories)
   - [Subcategories](#43-subcategories)
5. [Admin Product Controller (`/api/v1/admin`)](#5-admin-product-controller-apiv1admin)
   - [Products (Active & CRUD)](#51-products-active--crud)
   - [Deleted Products (Trash)](#52-deleted-products-trash)
   - [Product Images](#53-product-images)
   - [Product Variants](#54-product-variants)
   - [Deleted Variants (Trash)](#55-deleted-variants-trash)
6. [Public Taxonomy Controller (`/api/v1/catalog`)](#6-public-taxonomy-controller-apiv1catalog)
7. [Public Catalog Controller (`/api/v1/catalog`)](#7-public-catalog-controller-apiv1catalog)
8. [Error Reference](#8-error-reference)

---

## 1. Overview & Controllers

| Controller | Base Path | Access | Responsibility |
|---|---|---|---|
| `AdminCatalogController` | `/api/v1/admin` | `ROLE_ADMIN` | Create, update, delete, and reorder departments, categories, and subcategories |
| `AdminProductController` | `/api/v1/admin` | `ROLE_ADMIN` | Manage products, soft-deleted product trash, product images, product variants, and deleted variant trash |
| `PublicTaxonomyController` | `/api/v1/catalog` | Public (`GET`) | Browse storefront departments, categories, and subcategories |
| `PublicCatalogController` | `/api/v1/catalog` | Public (`GET`) | Browse/filter active products, homepage/department highlights, product details, and available sizes |

---

## 2. Authentication & Authorization

- **Public Endpoints (`GET /api/v1/catalog/**`)**: Accessible without authentication (`permitAll`).
- **Admin Endpoints (`/api/v1/admin/**`)**: Protected by both URL security rules (`SecurityConfig`) and `@PreAuthorize("hasRole('ADMIN')")`. Requires an authenticated user with `ROLE_ADMIN`.
- **Supported Auth Modes** (configured via `app.security.mode`):
  - **`dev-basic` (default)**: HTTP Basic Auth. Default admin credentials in `application.properties`: `admin` / `admin123` (`Authorization: Basic YWRtaW46YWRtaW4xMjM=`).
  - **`supabase-jwt`**: Bearer JWT (`Authorization: Bearer <access_token>`) with `admin` / `ROLE_ADMIN` inside `app_metadata.role` or `app_metadata.roles`.

---

## 3. Common Response Envelopes & Pagination

### `SuccessResponse<T>`
Used by single-resource, list, and mutation-with-payload endpoints:
```json
{
  "statusCode": 200,
  "message": "Product retrieved successfully",
  "timestamp": "2026-12-01T10:00:00.123456",
  "payload": {}
}
```
*(Note: `payload` is omitted when `null`.)*

### `PaginationResponse<List<T>>`
Used by paginated endpoints. Accepts standard Spring query parameters:
- `page`: **0-based** page index (default `0`). Note: the returned `page` field in the JSON body is **1-based** (`springPage + 1`).
- `size`: items per page (default `20`).
- `sort`: e.g. `sort=basePrice,asc` or `sort=createdAt,desc`.

```json
{
  "statusCode": 200,
  "message": "Products retrieved successfully",
  "page": 1,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3,
  "first": true,
  "last": false,
  "empty": false,
  "hasNext": true,
  "hasPrevious": false,
  "timestamp": "2026-12-01T10:00:00.123456",
  "payload": []
}
```

### `204 No Content`
Status-only mutations (`DELETE`, `PATCH` status/reorder/stock/restore, permanent single-item deletes) return HTTP `204 No Content` with an empty body.

### `ErrorResponse`
```json
{
  "statusCode": 400,
  "message": "Request validation failed",
  "error": "VALIDATION_ERROR",
  "details": {
    "title": "Product title is required."
  },
  "timestamp": "2026-12-01T10:00:00.123456",
  "path": "/api/v1/admin/products"
}
```

---

## 4. Admin Catalog Controller (`/api/v1/admin`)

### 4.1 Departments

#### 1. Create Department
- **Endpoint**: `POST /api/v1/admin/departments`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Creates a top-level department (e.g., Women, Men, Kids) and appends it to the end of `displayOrder`.
- **How to use it**:
  - `name` is required (`max 100`).
  - `slug` is optional (`max 50`). If blank or omitted, it is normalized from `name` (e.g. `"Ready to Wear"` -> `"ready-to-wear"`).
  - Duplicate slugs return `409 CONFLICT`.
- **Request Body**:
```json
{
  "slug": "women",
  "name": "Women",
  "iconUrl": "https://cdn.example.com/icons/women.svg"
}
```
- **Response (`201 Created`)**:
```json
{
  "statusCode": 201,
  "message": "Department created successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": "550e8400-e29b-41d4-a716-446655440000",
    "slug": "women",
    "name": "Women",
    "iconUrl": "https://cdn.example.com/icons/women.svg",
    "displayOrder": 1
  }
}
```

#### 2. Update Department
- **Endpoint**: `PUT /api/v1/admin/departments/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Updates department name, icon URL, and optionally its slug.
- **How to use it**:
  - Path variable `id`: Department `UUID`.
  - `slug` is only updated when provided and non-blank; omitting or sending blank preserves the existing slug.
- **Request Body**:
```json
{
  "slug": "women-atelier",
  "name": "Women Atelier",
  "iconUrl": "https://cdn.example.com/icons/women-new.svg"
}
```
- **Response (`200 OK`)**: `SuccessResponse<DepartmentResponse>` with `"Department updated successfully"`.

#### 3. Delete Department
- **Endpoint**: `DELETE /api/v1/admin/departments/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Permanently removes an empty department and normalizes remaining department `displayOrder` values (`1..N`).
- **How to use it**: Fails with `409 CONFLICT` if the department still contains categories.
- **Response**: `204 No Content`.

#### 4. Reorder Departments
- **Endpoint**: `PATCH /api/v1/admin/departments/reorder`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Sets the display order of all departments (used for navigation/homepage ordering).
- **How to use it**: `orderedIds` must contain **every** existing department UUID **exactly once** (missing or duplicate IDs return `400 BAD_REQUEST`). Assigns `displayOrder` `1..N` in list order.
- **Request Body**:
```json
{
  "orderedIds": [
    "550e8400-e29b-41d4-a716-446655440002",
    "550e8400-e29b-41d4-a716-446655440000"
  ]
}
```
- **Response**: `204 No Content`.

---

### 4.2 Categories

#### 5. Create Category
- **Endpoint**: `POST /api/v1/admin/categories`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Creates a category under a department and appends its `displayOrder` within that department.
- **How to use it**: `departmentId` (`UUID`) and `name` (`max 100`) are required. `slug` (`max 100`) must be unique within the department (`409 CONFLICT` on duplicate).
- **Request Body**:
```json
{
  "departmentId": "550e8400-e29b-41d4-a716-446655440000",
  "slug": "outerwear",
  "name": "Outerwear",
  "imageUrl": "https://cdn.example.com/categories/outerwear.jpg",
  "iconUrl": "https://cdn.example.com/icons/coat.svg"
}
```
- **Response (`201 Created`)**:
```json
{
  "statusCode": 201,
  "message": "Category created successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": "660e8400-e29b-41d4-a716-446655440010",
    "slug": "outerwear",
    "name": "Outerwear",
    "imageUrl": "https://cdn.example.com/categories/outerwear.jpg",
    "iconUrl": "https://cdn.example.com/icons/coat.svg",
    "displayOrder": 1
  }
}
```

#### 6. Update Category
- **Endpoint**: `PUT /api/v1/admin/categories/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Updates category details, moves it to another department if `departmentId` changed, and updates slug if non-blank.
- **How to use it**: Path variable `id` is the Category `UUID`. Slug uniqueness is validated against the target `departmentId`.
- **Request Body**: Same schema as Create Category.
- **Response (`200 OK`)**: `SuccessResponse<CategoryResponse>` with `"Category updated successfully"`.

#### 7. Delete Category
- **Endpoint**: `DELETE /api/v1/admin/categories/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Deletes an empty category and normalizes `displayOrder` of remaining categories in the same department.
- **How to use it**: Fails with `409 CONFLICT` if the category still has subcategories.
- **Response**: `204 No Content`.

#### 8. Reorder Categories in a Department
- **Endpoint**: `PATCH /api/v1/admin/categories/reorder/{departmentId}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Reorders all categories belonging to `{departmentId}`.
- **How to use it**: `orderedIds` must contain every category UUID in that department exactly once (`400 BAD_REQUEST` otherwise; `404 NOT_FOUND` if department does not exist).
- **Request Body**:
```json
{
  "orderedIds": [
    "660e8400-e29b-41d4-a716-446655440011",
    "660e8400-e29b-41d4-a716-446655440010"
  ]
}
```
- **Response**: `204 No Content`.

---

### 4.3 Subcategories

#### 9. Create Subcategory
- **Endpoint**: `POST /api/v1/admin/subcategories`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Creates a subcategory (leaf node assigned to products) under a category.
- **How to use it**: `categoryId` (`UUID`) and `name` (`max 100`) are required. `slug` (`max 100`) is optional and must be unique within the category.
- **Request Body**:
```json
{
  "categoryId": "660e8400-e29b-41d4-a716-446655440010",
  "slug": "trench-coats",
  "name": "Trench Coats",
  "iconUrl": "https://cdn.example.com/icons/trench.svg"
}
```
- **Response (`201 Created`)**:
```json
{
  "statusCode": 201,
  "message": "Subcategory created successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": "770e8400-e29b-41d4-a716-446655440020",
    "slug": "trench-coats",
    "name": "Trench Coats",
    "iconUrl": "https://cdn.example.com/icons/trench.svg"
  }
}
```

#### 10. Update Subcategory
- **Endpoint**: `PUT /api/v1/admin/subcategories/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Updates subcategory metadata and/or moves it to a different parent category.
- **How to use it**: Path variable `id` is the Subcategory `UUID`. Re-validates slug uniqueness against the current/new category.
- **Request Body**: Same schema as Create Subcategory.
- **Response (`200 OK`)**: `SuccessResponse<SubcategoryResponse>` with `"Subcategory updated successfully"`.

#### 11. Delete Subcategory
- **Endpoint**: `DELETE /api/v1/admin/subcategories/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Permanently removes a subcategory that has no products assigned.
- **How to use it**: Fails with `409 CONFLICT` if any product references this subcategory (`existsBySubcategoryId`).
- **Response**: `204 No Content`.

---

## 5. Admin Product Controller (`/api/v1/admin`)

### 5.1 Products (Active & CRUD)

#### 1. List & Filter Products (Admin)
- **Endpoint**: `GET /api/v1/admin/products`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Lists non-deleted products for the admin dashboard with full filtering (including both active and inactive items).
- **How to use it**: Pass filter fields as query parameters alongside `page`, `size` (default `20`), `sort` (default `createdAt,desc`).
  - **Important**: `isNew` defaults to `true` in `ProductFilterRequest` when omitted. Pass `isNew=` (empty) to include both new and non-new products, or `isNew=false` for non-new products.
  - Note: List responses omit `variants` (`variants` is `null` and excluded by `@JsonInclude(NON_NULL)`).
- **Query Parameters**:
  - `searchTerm` (String, matches `title` or `brand`, case-insensitive)
  - `departmentId` (`UUID`)
  - `categoryId` (`UUID`)
  - `subcategoryId` (`UUID`)
  - `minPrice` (`BigDecimal`, default `0`, `>= 0.0`)
  - `maxPrice` (`BigDecimal`, `>= 0.0`)
  - `isNew` (`Boolean`, **default `true`**)
  - `isFeatured` (`Boolean`)
  - `active` (`Boolean` — `true`, `false`, or omit for both)
  - `sizes` (`List<String>`, e.g. `sizes=S&sizes=M`)
- **Example Request**:
  `GET /api/v1/admin/products?searchTerm=coat&active=true&isNew=&page=0&size=20`
- **Response (`200 OK`)**: `PaginationResponse<List<ProductResponse>>` (without `variants`).

#### 2. Get Product Detail (Admin)
- **Endpoint**: `GET /api/v1/admin/products/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Fetches complete product details (images, variants, subcategory) for editing in the admin portal, including inactive products (excludes soft-deleted products).
- **How to use it**: Path variable `id` is `Integer`. Returns `404 NOT_FOUND` if the product does not exist or is soft-deleted.
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Product retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": 101,
    "uuidId": "880e8400-e29b-41d4-a716-446655440101",
    "title": "Cashmere Trench Coat",
    "brand": "MA Atelier",
    "description": "Double-breasted tailored coat",
    "material": "100% Cashmere",
    "care": "Dry clean only",
    "basePrice": 382.50,
    "originalPrice": 450.00,
    "discountPercent": 15,
    "rating": 5.0,
    "reviewCount": 0,
    "isNew": true,
    "isFeatured": false,
    "createdAt": "2026-12-01T09:00:00Z",
    "updatedAt": "2026-12-01T09:00:00Z",
    "images": [
      {
        "id": "990e8400-e29b-41d4-a716-446655440201",
        "imageUrl": "https://example.supabase.co/storage/v1/object/public/catalog-media/products/880e.../img.jpg",
        "displayOrder": 1
      }
    ],
    "variants": [
      {
        "id": "aa0e8400-e29b-41d4-a716-446655440301",
        "sku": "MA-COAT-BLK-M",
        "colorName": "Noir",
        "colorHex": "#111111",
        "size": "M",
        "stockQuantity": 10,
        "priceOverride": null,
        "createdAt": "2026-12-01T09:00:00Z"
      }
    ],
    "subcategory": {
      "id": "770e8400-e29b-41d4-a716-446655440020",
      "slug": "trench-coats",
      "name": "Trench Coats",
      "iconUrl": "https://cdn.example.com/icons/trench.svg"
    }
  }
}
```

#### 3. Create Product (Multipart)
- **Endpoint**: `POST /api/v1/admin/products`
- **Auth**: `ROLE_ADMIN`
- **Content-Type**: `multipart/form-data`
- **What it is used for**: Creates a new product, optionally attaches initial variants, uploads product images to Supabase Storage, and calculates `basePrice`.
- **How to use it**:
  - Form field `product`: JSON string representing `ProductRequest` (converted automatically by `StringToProductRequestConverter`).
  - Form field `images`: optional repeated binary file parts. Allowed formats (validated by file signature): **JPEG, PNG, WebP**, max **5 MB** per image (`supabase.max-image-size-bytes`).
  - `basePrice` is computed server-side as `originalPrice * (100 - discountPercent) / 100` (rounded to 2 decimal places).
  - If any upload fails, uploaded storage files are automatically cleaned up and the DB transaction rolls back.
- **Example Request (`cURL`)**:
```bash
curl -X POST http://localhost:8080/api/v1/admin/products \
  -u admin:admin123 \
  -F 'product={"subcategoryId":"770e8400-e29b-41d4-a716-446655440020","title":"Cashmere Trench Coat","brand":"MA Atelier","description":"Tailored coat","material":"100% Cashmere","care":"Dry clean","originalPrice":450.00,"discountPercent":15,"isNew":true,"isFeatured":false,"variants":[{"sku":"MA-COAT-BLK-M","colorName":"Noir","colorHex":"#111111","size":"M","stockQuantity":10,"priceOverride":null}]}' \
  -F 'images=@./front.jpg' \
  -F 'images=@./back.jpg'
```
- **Response (`201 Created`)**: `SuccessResponse<ProductResponse>` (detail shape with `images`, `variants`, and `subcategory`).

#### 4. Update Product
- **Endpoint**: `PUT /api/v1/admin/products/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Updates core product fields, subcategory assignment, and recalculates `basePrice`.
- **How to use it**:
  - `variants` in `ProductRequest` is ignored on update; use the dedicated variant endpoints to manage variants.
  - Use `POST/DELETE/PATCH .../images` endpoints to manage images.
- **Request Body (`application/json`)**:
```json
{
  "subcategoryId": "770e8400-e29b-41d4-a716-446655440020",
  "title": "Cashmere Trench Coat (Updated)",
  "brand": "MA Atelier",
  "description": "Updated description",
  "material": "100% Cashmere",
  "care": "Dry clean only",
  "originalPrice": 500.00,
  "discountPercent": 10,
  "isNew": true,
  "isFeatured": true
}
```
- **Response (`200 OK`)**: `SuccessResponse<ProductResponse>` with `"Product updated successfully"`.

#### 5. Update Product Active Status
- **Endpoint**: `PATCH /api/v1/admin/products/{id}/status?isActive={boolean}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Toggles whether a product is visible on public storefront endpoints without deleting it.
- **How to use it**: Pass `isActive` as a required query parameter (`true` or `false`).
- **Response**: `204 No Content`.

#### 6. Soft-Delete Product
- **Endpoint**: `DELETE /api/v1/admin/products/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Moves a product to trash by setting `deletedAt = Instant.now()`. Hides it from active admin and public catalog endpoints while allowing restoration later.
- **Response**: `204 No Content`.

---

### 5.2 Deleted Products (Trash)

#### 7. List & Filter Deleted Products
- **Endpoint**: `GET /api/v1/admin/products/deleted`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Lists soft-deleted products in the admin trash bin with search, taxonomy, price, and deletion-date range filters.
- **How to use it**: Pass `AdminDeletedProductFilterRequest` fields as query params. Default pagination: `size=20`, `sort=deletedAt,desc`.
- **Query Parameters**:
  - `searchTerm`, `departmentId`, `categoryId`, `subcategoryId`, `minPrice`, `maxPrice`
  - `deletedFrom` (`Instant` in ISO-8601 UTC, e.g. `2026-11-01T00:00:00Z`)
  - `deletedTo` (`Instant` in ISO-8601 UTC, e.g. `2026-12-01T23:59:59Z`)
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Deleted products retrieved successfully",
  "page": 1,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true,
  "empty": false,
  "hasNext": false,
  "hasPrevious": false,
  "timestamp": "2026-12-01T10:00:00",
  "payload": [
    {
      "id": 101,
      "uuidId": "880e8400-e29b-41d4-a716-446655440101",
      "title": "Cashmere Trench Coat",
      "brand": "MA Atelier",
      "basePrice": 382.50,
      "originalPrice": 450.00,
      "discountPercent": 15,
      "thumbnailUrl": "https://example.supabase.co/storage/v1/object/public/catalog-media/products/880e.../img.jpg",
      "departmentName": "Women",
      "categoryName": "Outerwear",
      "subcategoryName": "Trench Coats",
      "isActive": true,
      "deletedAt": "2026-12-01T09:30:00Z"
    }
  ]
}
```

#### 8. Restore Deleted Product
- **Endpoint**: `PATCH /api/v1/admin/products/{id}/restore`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Restores a soft-deleted product back into the catalog (`deletedAt = null`).
- **How to use it**: Returns `404 NOT_FOUND` if the product does not exist or is not currently soft-deleted (`deletedAt == null`).
- **Response**: `204 No Content`.

#### 9. Permanently Delete Product
- **Endpoint**: `DELETE /api/v1/admin/products/{id}/permanent`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Hard-deletes a single soft-deleted product from the database and deletes its stored images from Supabase Storage.
- **How to use it**:
  - Only operates on already soft-deleted products (`deletedAt == null` returns `404 NOT_FOUND`).
  - Database deletion is flushed before touching Supabase Storage; if the product is referenced by existing order items (`order_items`), it rolls back cleanly with `409 CONFLICT` without deleting images.
- **Response**: `204 No Content`.

#### 10. Clear All Deleted Products (Empty Trash)
- **Endpoint**: `DELETE /api/v1/admin/products/deleted`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Permanently deletes all soft-deleted products in batches of 50 (each item in its own transaction) and cleans up their Supabase images.
- **How to use it**: Returns the number of permanently deleted products. If a product cannot be deleted due to foreign-key references (e.g. past orders), it stops and returns `409 CONFLICT` while preserving already-completed deletions.
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Deleted products cleared successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "deletedCount": 5
  }
}
```

---

### 5.3 Product Images

#### 11. Add Images to Product
- **Endpoint**: `POST /api/v1/admin/products/{productId}/images`
- **Auth**: `ROLE_ADMIN`
- **Content-Type**: `multipart/form-data`
- **What it is used for**: Uploads one or more additional images to Supabase Storage and appends them to the product's `displayOrder`.
- **How to use it**: Send one or more files under form part name `images` (JPEG, PNG, WebP).
- **Response (`201 Created`)**:
```json
{
  "statusCode": 201,
  "message": "Product images added successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": [
    {
      "id": "990e8400-e29b-41d4-a716-446655440202",
      "imageUrl": "https://example.supabase.co/storage/v1/object/public/catalog-media/products/880e.../img2.webp",
      "displayOrder": 2
    }
  ]
}
```

#### 12. Remove Product Image
- **Endpoint**: `DELETE /api/v1/admin/products/images/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Deletes an image from Supabase Storage and the database, then normalizes `displayOrder` (`1..N`) for the remaining images of that product.
- **How to use it**: Path variable `id` is the `ProductImage` `UUID`.
- **Response**: `204 No Content`.

#### 13. Reorder Product Images
- **Endpoint**: `PATCH /api/v1/admin/products/{productId}/images/reorder`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Reorders gallery images (e.g. changing which image has `displayOrder = 1` as primary thumbnail).
- **How to use it**: `orderedIds` must include **every** image `UUID` belonging to `{productId}` exactly once.
- **Request Body**:
```json
{
  "orderedIds": [
    "990e8400-e29b-41d4-a716-446655440202",
    "990e8400-e29b-41d4-a716-446655440201"
  ]
}
```
- **Response**: `204 No Content`.

---

### 5.4 Product Variants

#### 14. Add Variant to Product
- **Endpoint**: `POST /api/v1/admin/products/{productId}/variants`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Adds a new SKU/color/size variant to an active, non-deleted product.
- **How to use it**:
  - Fails with `409 CONFLICT` if the product is inactive or soft-deleted, if `sku` already exists globally, or if `(productId, colorName, size)` already exists.
  - Validation: `sku` (`@NotBlank`, max 64), `colorName` (`@NotBlank`, max 50), `colorHex` (`^#[0-9A-Fa-f]{6}$`), `size` (`@NotBlank`, max 20), `stockQuantity` (`>= 0`), `priceOverride` (optional, `>= 0.01`).
- **Request Body**:
```json
{
  "sku": "MA-COAT-IVR-L",
  "colorName": "Ivory",
  "colorHex": "#FFFFF0",
  "size": "L",
  "stockQuantity": 15,
  "priceOverride": 410.00
}
```
- **Response (`201 Created`)**:
```json
{
  "statusCode": 201,
  "message": "Product variant added successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": "aa0e8400-e29b-41d4-a716-446655440302",
    "sku": "MA-COAT-IVR-L",
    "colorName": "Ivory",
    "colorHex": "#FFFFF0",
    "size": "L",
    "stockQuantity": 15,
    "priceOverride": 410.00,
    "createdAt": "2026-12-01T10:00:00Z"
  }
}
```

#### 15. Update Variant
- **Endpoint**: `PUT /api/v1/admin/products/variants/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Updates variant `sku`, `colorName`, `colorHex`, `size`, and `priceOverride` for a non-deleted variant of an active, non-deleted product.
- **How to use it**: Does **not** accept `stockQuantity` (use the stock adjustment endpoint instead). Validates uniqueness of `sku` and `(productId, colorName, size)` excluding `{id}`.
- **Request Body**:
```json
{
  "sku": "MA-COAT-IVR-XL",
  "colorName": "Ivory",
  "colorHex": "#FFFFF0",
  "size": "XL",
  "priceOverride": 420.00
}
```
- **Response (`200 OK`)**: `SuccessResponse<ProductVariantResponse>` with `"Product variant updated successfully"`.

#### 16. Adjust Variant Stock
- **Endpoint**: `PATCH /api/v1/admin/products/variants/{variantId}/stock`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Safely increments or decrements `stockQuantity` using a pessimistic write lock (`SELECT ... FOR UPDATE`).
- **How to use it**: `quantity` is a **delta** (positive to restock, negative to deduct). Fails with `400 BAD_REQUEST` if `currentStock + quantity < 0`, or `409 CONFLICT` if the parent product is inactive/deleted.
- **Request Body**:
```json
{
  "quantity": -3
}
```
- **Response**: `204 No Content`.

#### 17. Soft-Delete Variant
- **Endpoint**: `DELETE /api/v1/admin/products/variants/{id}`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Soft-deletes a variant (`isActive = false`, `deletedAt = Instant.now()`), hiding it from product detail responses while keeping historical references intact.
- **How to use it**: Requires the parent product to be active and not soft-deleted.
- **Response**: `204 No Content`.

---

### 5.5 Deleted Variants (Trash)

#### 18. List & Search Deleted Variants
- **Endpoint**: `GET /api/v1/admin/products/variants/deleted`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Lists soft-deleted variants in trash with optional case-insensitive partial search across `sku`, `size`, and `colorName`.
- **How to use it**: Query parameter `searchTerm` (optional). Default pagination: `size=20`, `sort=deletedAt,desc`.
- **Example Request**:
  `GET /api/v1/admin/products/variants/deleted?searchTerm=ivory&page=0&size=20`
- **Response (`200 OK`)**: `PaginationResponse<List<ProductVariantResponse>>` with `"Deleted product variants retrieved successfully"`.

#### 19. Restore Deleted Variant
- **Endpoint**: `PATCH /api/v1/admin/products/variants/{id}/restore`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Restores a soft-deleted variant (`deletedAt = null`, `isActive = true`).
- **How to use it**: Returns `404 NOT_FOUND` if the variant does not exist or is not soft-deleted; returns `409 CONFLICT` if the parent product is inactive or soft-deleted.
- **Response**: `204 No Content`.

#### 20. Permanently Delete Variant
- **Endpoint**: `DELETE /api/v1/admin/products/variants/{id}/permanent`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Hard-deletes a soft-deleted variant from the database.
- **How to use it**: Returns `404 NOT_FOUND` if the variant is not soft-deleted; returns `409 CONFLICT` if referenced by existing order items (`order_items`).
- **Response**: `204 No Content`.

#### 21. Clear All Deleted Variants (Empty Trash)
- **Endpoint**: `DELETE /api/v1/admin/products/variants/deleted`
- **Auth**: `ROLE_ADMIN`
- **What it is used for**: Bulk-deletes all variants with `deletedAt IS NOT NULL` in a single query.
- **How to use it**: Returns `409 CONFLICT` if any deleted variant is referenced by existing order items (`order_items`).
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Deleted product variants cleared successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "deletedCount": 7
  }
}
```

---

## 6. Public Taxonomy Controller (`/api/v1/catalog`)

All endpoints below are public (`GET`, no authentication required) and intended for storefront navigation menus, category trees, and filter dropdowns.

#### 1. Get All Departments
- **Endpoint**: `GET /api/v1/catalog/departments`
- **What it is used for**: Fetches top-level storefront departments sorted by `displayOrder` ascending (`categories` omitted).
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Departments retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": [
    {
      "id": "550e8400-e29b-41d4-a716-446655440000",
      "slug": "women",
      "name": "Women",
      "iconUrl": "https://cdn.example.com/icons/women.svg",
      "displayOrder": 1
    }
  ]
}
```

#### 2. Get All Categories
- **Endpoint**: `GET /api/v1/catalog/categories`
- **What it is used for**: Fetches all categories across departments sorted by `displayOrder` ascending (`subcategories` omitted).
- **Response (`200 OK`)**: `SuccessResponse<List<CategoryResponse>>`.

#### 3. Get Category Detail (with Subcategories)
- **Endpoint**: `GET /api/v1/catalog/categories/{categoryId}`
- **What it is used for**: Fetches a single category along with its nested `subcategories` list.
- **How to use it**: Path variable `categoryId` (`UUID`). Returns `404 NOT_FOUND` if not found.
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Category retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "id": "660e8400-e29b-41d4-a716-446655440010",
    "slug": "outerwear",
    "name": "Outerwear",
    "imageUrl": "https://cdn.example.com/categories/outerwear.jpg",
    "iconUrl": "https://cdn.example.com/icons/coat.svg",
    "displayOrder": 1,
    "subcategories": [
      {
        "id": "770e8400-e29b-41d4-a716-446655440020",
        "slug": "trench-coats",
        "name": "Trench Coats",
        "iconUrl": "https://cdn.example.com/icons/trench.svg"
      }
    ]
  }
}
```

#### 4. Get Categories by Department
- **Endpoint**: `GET /api/v1/catalog/departments/{departmentId}/categories`
- **What it is used for**: Fetches categories belonging to a department ordered by `displayOrder` ascending (`subcategories` omitted).
- **Response (`200 OK`)**: `SuccessResponse<List<CategoryResponse>>`.

#### 5. Get All Subcategories
- **Endpoint**: `GET /api/v1/catalog/subcategories`
- **What it is used for**: Fetches all subcategories across the catalog.
- **Response (`200 OK`)**: `SuccessResponse<List<SubcategoryResponse>>`.

#### 6. Get Subcategories by Category
- **Endpoint**: `GET /api/v1/catalog/categories/{categoryId}/subcategories`
- **What it is used for**: Fetches subcategories belonging to a given `{categoryId}`.
- **Response (`200 OK`)**: `SuccessResponse<List<SubcategoryResponse>>`.

---

## 7. Public Catalog Controller (`/api/v1/catalog`)

All endpoints below are public (`GET`, no authentication required) and enforce `isActive = true` and `deletedAt IS NULL`.

#### 1. Browse & Filter Storefront Products
- **Endpoint**: `GET /api/v1/catalog/products`
- **What it is used for**: Powers storefront catalog listing, search, and multi-facet filtering.
- **How to use it**:
  - Automatically restricts results to `isActive = true` and `deletedAt IS NULL` (even if `active=false` is passed in query params).
  - **Important**: `isNew` defaults to `true` when omitted. Pass `isNew=` (empty) to search across all active products, or `isNew=false` for non-new items.
  - Response items omit `variants` (`null`, excluded from JSON).
- **Query Parameters**: `searchTerm`, `departmentId`, `categoryId`, `subcategoryId`, `minPrice` (default `0`), `maxPrice`, `isNew` (default `true`), `isFeatured`, `sizes` (list), `page` (default `0`), `size` (default `20`), `sort` (default `createdAt,desc`).
- **Response (`200 OK`)**: `PaginationResponse<List<ProductResponse>>`.

#### 2. Get Storefront Product Detail
- **Endpoint**: `GET /api/v1/catalog/products/{id}`
- **What it is used for**: Renders the product detail page with gallery `images`, active `variants`, and `subcategory`.
- **How to use it**: Path variable `id` (`Integer`). Returns `404 NOT_FOUND` if the product is soft-deleted or `isActive = false`.
- **Response (`200 OK`)**: `SuccessResponse<ProductResponse>` (detail shape including `variants`).

#### 3. Get Department Highlight Products
- **Endpoint**: `GET /api/v1/catalog/departments/{departmentId}/products?size=4`
- **What it is used for**: Fetches two curated sections for a department landing view: `newProducts` (`isNew = true`) and `trendingProducts` (`isFeatured = true`), ordered newest first.
- **How to use it**: Query parameter `size` defaults to `4` and must be `>= 1` (`400 BAD_REQUEST` if `< 1`).
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Department products retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "newProducts": [],
    "trendingProducts": []
  }
}
```

#### 4. Get Homepage Products
- **Endpoint**: `GET /api/v1/catalog/products/homepage?size=4`
- **What it is used for**: Fetches `exclusiveProducts` (`isFeatured = true`) and `bestSellingProducts` (ranked by paid/fulfilled `order_items` quantity) for the storefront homepage.
- **How to use it**: Query parameter `size` defaults to `4` (`>= 1`). If fewer than `size` results match, both lists automatically fall back to filling up to `size` with remaining eligible active products.
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Homepage products retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": {
    "exclusiveProducts": [],
    "bestSellingProducts": []
  }
}
```

#### 5. Get Available Sizes
- **Endpoint**: `GET /api/v1/catalog/sizes`
- **What it is used for**: Populates storefront size filter chips with distinct `size` values currently belonging to active, non-deleted variants of active, non-deleted products (sorted alphabetically).
- **Response (`200 OK`)**:
```json
{
  "statusCode": 200,
  "message": "Available sizes retrieved successfully",
  "timestamp": "2026-12-01T10:00:00",
  "payload": ["L", "M", "S", "XL"]
}
```

---

## 8. Error Reference

| HTTP Status | Error Code | Trigger Conditions |
|---|---|---|
| `400 Bad Request` | `VALIDATION_ERROR` / `BAD_REQUEST` | DTO validation failure (with `details` map), invalid UUID/integer path/query parameter, `size < 1`, invalid `orderedIds`, negative stock result |
| `401 Unauthorized` | `Unauthorized` | Missing or invalid Basic Auth / JWT credentials on `/api/v1/admin/**` |
| `403 Forbidden` | `ACCESS_DENIED` / `Forbidden` | Authenticated user without `ROLE_ADMIN` calling `/api/v1/admin/**` |
| `404 Not Found` | `NOT_FOUND` | Unknown route, missing/deleted product/category/variant/image, inactive product on public detail endpoint, or restoring/hard-deleting an item that is not soft-deleted |
| `409 Conflict` | `CONFLICT` | Duplicate slug/SKU/color+size, deleting non-empty department/category/subcategory, managing variants on inactive/deleted product, or hard-deleting records referenced by `order_items` |
| `503 Service Unavailable` | `STORAGE_ERROR` | Supabase Storage upload/delete failure or missing service role key |
