# MA E-Commerce: Flutter Model & Service Migration Guide
**Target Codebase**: `ecormmerce_ma` (Flutter Mobile)  
**Objective**: Transition from local JSON mock data to live Spring Boot REST APIs + Supabase Auth & Realtime  
**Authoritative DDL Source**: [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md)

---

## 1. Executive Summary

The frontend UI implementation is completed and functional. However, the existing Flutter models in [`lib/models/`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/models) were designed against static mock JSON files (`assets/json/`). 

To connect cleanly to the canonical backend without breaking existing UI widgets, this guide details:
1. **Model Updates**: Exact field additions and backwards-compatible adapters.
2. **Address Model Consolidation**: Merging duplicate `ShippingAddress` and `UserAddress` into a single canonical entity.
3. **Cart Item Paradigm Migration**: Introducing `variantId` so shopping bag operations sync with PostgreSQL `user_cart_items`.
4. **Service Architecture Transition**: Evolving `MockDataService` into repository/service classes powered by `dio` and `supabase_flutter`.

---

## 2. Model-by-Model Migration Specs

### 2.1 `CartItem` & Address Consolidation (`lib/models/cart_item.dart`)

#### The Problem
- The current `CartItem` identifies items by `productId` (int) + `color` (string) + `size` (string).
- The canonical backend identifies items in `user_cart_items` by `variantId` (UUID).
- The file also contains a `ShippingAddress` class that duplicates `UserAddress` from `user_profile.dart`.

#### The Solution: Updated `CartItem`
Add `variantId` (UUID string) while keeping `color`, `size`, and `productId` for UI display compatibility:

```dart
class CartItem {
  final String id;              // UUID from backend user_cart_items.id
  final String variantId;       // UUID from product_variants.id (CRITICAL FOR BACKEND)
  final int productId;          // For navigation to product details
  final String title;
  final String brand;
  final double price;           // Current price resolved by backend
  final double originalPrice;
  final String color;           // Display name (e.g. "Noir")
  final String colorHex;        // Hex code for color dot (#111111)
  final String size;            // Size label (e.g. "M")
  int quantity;
  final String imageUrl;
  bool isSelected;

  CartItem({
    required this.id,
    required this.variantId,
    required this.productId,
    required this.title,
    required this.brand,
    required this.price,
    required this.originalPrice,
    required this.color,
    this.colorHex = '#111111',
    required this.size,
    required this.quantity,
    required this.imageUrl,
    this.isSelected = true,
  });

  factory CartItem.fromJson(Map<String, dynamic> json) {
    return CartItem(
      id: json['id'] as String? ?? '',
      variantId: json['variantId'] as String? ?? json['variant_id'] as String? ?? '',
      productId: json['productId'] is num
          ? (json['productId'] as num).toInt()
          : int.tryParse(json['productId']?.toString() ?? '0') ?? 0,
      title: json['title'] as String? ?? '',
      brand: json['brand'] as String? ?? '',
      price: (json['price'] as num?)?.toDouble() ?? 0.0,
      originalPrice: (json['originalPrice'] as num?)?.toDouble() ?? 0.0,
      color: json['color'] as String? ?? '',
      colorHex: json['colorHex'] as String? ?? '#111111',
      size: json['size'] as String? ?? '',
      quantity: (json['quantity'] as num?)?.toInt() ?? 1,
      imageUrl: json['imageUrl'] as String? ?? '',
      isSelected: json['isSelected'] as bool? ?? true,
    );
  }

  Map<String, dynamic> toJson() => {
    'id': id,
    'variantId': variantId,
    'productId': productId,
    'quantity': quantity,
    'isSelected': isSelected,
  };
}
```

---

### 2.2 Canonical Address Model (`lib/models/user_address.dart`)

Consolidate `ShippingAddress` (from `cart_item.dart`) and `UserAddress` (from `user_profile.dart`) into one robust class matching the PostgreSQL `user_addresses` table:

```dart
class UserAddress {
  final String id;
  final String label;            // 'Home', 'Work', 'Atelier'
  final String recipientName;    // Full name of person receiving
  final String phone;            // Contact number for delivery driver
  final String street;           // Street address / building / villa
  final String city;             // City / Province
  final String country;          // Default 'Cambodia'
  final String? postalCode;
  final double? latitude;        // PostGIS Point latitude
  final double? longitude;       // PostGIS Point longitude
  final bool isDefault;

  UserAddress({
    required this.id,
    this.label = 'Home',
    required this.recipientName,
    required this.phone,
    required this.street,
    required this.city,
    this.country = 'Cambodia',
    this.postalCode,
    this.latitude,
    this.longitude,
    this.isDefault = false,
  });

  factory UserAddress.fromJson(Map<String, dynamic> json) {
    return UserAddress(
      id: json['id'] as String? ?? '',
      label: json['label'] as String? ?? 'Home',
      recipientName: json['recipientName'] as String? ?? json['name'] as String? ?? '',
      phone: json['phone'] as String? ?? '',
      street: json['street'] as String? ?? '',
      city: json['city'] as String? ?? '',
      country: json['country'] as String? ?? 'Cambodia',
      postalCode: json['postalCode'] as String?,
      latitude: (json['latitude'] as num?)?.toDouble(),
      longitude: (json['longitude'] as num?)?.toDouble(),
      isDefault: json['isDefault'] as bool? ?? false,
    );
  }

  Map<String, dynamic> toJson() => {
    'id': id,
    'label': label,
    'recipientName': recipientName,
    'phone': phone,
    'street': street,
    'city': city,
    'country': country,
    'postalCode': postalCode,
    'latitude': latitude,
    'longitude': longitude,
    'isDefault': isDefault,
  };
}
```

---

### 2.3 `Product` & `ProductVariant` Updates (`lib/models/product.dart`)

Add the missing `department` field and a typed `ProductVariant` class:

```dart
class ProductVariant {
  final String id;              // UUID matching product_variants.id
  final String sku;             // e.g. "MA-COAT-NOIR-M"
  final String colorName;       // e.g. "Noir"
  final String colorHex;        // e.g. "#111111"
  final String size;            // e.g. "M"
  final int stockQuantity;      // e.g. 12
  final double? priceOverride;

  ProductVariant({
    required this.id,
    required this.sku,
    required this.colorName,
    required this.colorHex,
    required this.size,
    required this.stockQuantity,
    this.priceOverride,
  });

  factory ProductVariant.fromJson(Map<String, dynamic> json) {
    return ProductVariant(
      id: json['id'] as String? ?? '',
      sku: json['sku'] as String? ?? '',
      colorName: json['colorName'] as String? ?? '',
      colorHex: json['colorHex'] as String? ?? '#000000',
      size: json['size'] as String? ?? '',
      stockQuantity: (json['stockQuantity'] as num?)?.toInt() ?? 0,
      priceOverride: (json['priceOverride'] as num?)?.toDouble(),
    );
  }
}
```

In `Product`:
- Add `final String department;` (e.g. `'women'`, `'men'`, `'kids'`, `'accessories'`).
- Add `final List<ProductVariant> variants;` to enable instant stock lookups when a user selects a size/color combination on the Product Details screen.

---

### 2.4 User Profile Alignment (`lib/models/user_profile.dart`)

```dart
class UserProfile {
  final String id;               // UUID from Supabase auth.users.id
  final String email;
  final String fullName;
  final String? phoneNumber;
  final String? avatarUrl;
  final String tier;             // 'Member', 'Gold', 'VIP'
  final String role;             // 'ROLE_CUSTOMER', 'ROLE_COURIER', 'ROLE_ADMIN'
  final int ordersCount;         // Computed aggregate from backend
  final int wishlistCount;       // Computed aggregate from backend
  final List<UserAddress> addresses;
  final List<UserPaymentMethod> paymentMethods;

  UserProfile({
    required this.id,
    required this.email,
    required this.fullName,
    this.phoneNumber,
    this.avatarUrl,
    this.tier = 'Member',
    this.role = 'ROLE_CUSTOMER',
    this.ordersCount = 0,
    this.wishlistCount = 0,
    this.addresses = const [],
    this.paymentMethods = const [],
  });
  // ... fromJson / toJson implementations
}
```

---

## 3. Service Layer Evolution: From Mock to Live API

Currently, [`MockDataService`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/services/mock_data_service.dart) holds all state in memory. We recommend a phased migration:

```mermaid
flowchart LR
    subgraph PhaseA ["Phase 1 (Current)"]
        UI1["Flutter Screens"] --> MDS["MockDataService (Singleton ChangeNotifier)"]
        MDS --> JSON["assets/json/*.json"]
    end

    subgraph PhaseB ["Phase 2 (Hybrid Adapter)"]
        UI2["Flutter Screens"] --> MDS2["MockDataService"]
        MDS2 --> API["ApiClient (Dio + Supabase Auth Header)"]
        API --> Spring["Spring Boot 3.x Backend"]
    end

    subgraph PhaseC ["Phase 3 (Clean Domain Architecture)"]
        UI3["Flutter Screens"] --> Providers["Feature Providers / BLoC / Riverpod"]
        Providers --> Repos["CatalogRepo, CartRepo, OrderRepo"]
        Repos --> Supa["Supabase Realtime + Spring Boot REST"]
    end
```

### Implementing the HTTP Client with Automatic Supabase Token Injection

```dart
import 'package:dio/dio.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

class ApiClient {
  static final ApiClient _instance = ApiClient._internal();
  factory ApiClient() => _instance;

  late final Dio dio;

  ApiClient._internal() {
    dio = Dio(BaseOptions(
      baseUrl: 'http://localhost:8080/api/v1', // Or your cloud backend URL
      connectTimeout: const Duration(seconds: 10),
      receiveTimeout: const Duration(seconds: 10),
      headers: {'Content-Type': 'application/json'},
    ));

    // Automatically attach Supabase JWT to every request sent to Spring Boot
    dio.interceptors.add(InterceptorsWrapper(
      onRequest: (options, handler) async {
        final session = Supabase.instance.client.auth.currentSession;
        if (session != null) {
          options.headers['Authorization'] = 'Bearer ${session.accessToken}';
        }
        return handler.next(options);
      },
    ));
  }
}
```

---

## 4. Bakong KHQR Payment Screen & Real-Time Listener

### Flutter Implementation: `BakongKhqrPaymentSheet.dart`

Uses `qr_flutter` to render the dynamic EMVCo KHQR code, `url_launcher` for deep-linking into Bakong / mobile banking apps, and `supabase_flutter` for instant payment confirmation:

```dart
import 'dart:async';
import 'package:flutter/material.dart';
import 'package:qr_flutter/qr_flutter.dart';
import 'package:supabase_flutter/supabase_flutter.dart';
import 'package:url_launcher/url_launcher.dart';

class BakongKhqrPaymentSheet extends StatefulWidget {
  final String orderId;
  final String orderNumber;
  final double amountUsd;
  final int amountKhr;
  final String qrString;
  final String? deepLink;
  final DateTime expiresAt;

  const BakongKhqrPaymentSheet({
    super.key,
    required this.orderId,
    required this.orderNumber,
    required this.amountUsd,
    required this.amountKhr,
    required this.qrString,
    this.deepLink,
    required this.expiresAt,
  });

  @override
  State<BakongKhqrPaymentSheet> createState() => _BakongKhqrPaymentSheetState();
}

class _BakongKhqrPaymentSheetState extends State<BakongKhqrPaymentSheet> {
  late RealtimeChannel _channel;
  late Timer _countdownTimer;
  late Duration _remaining;

  @override
  void initState() {
    super.initState();
    _remaining = widget.expiresAt.difference(DateTime.now());
    
    // Countdown timer for 5-minute QR validity
    _countdownTimer = Timer.periodic(const Duration(seconds: 1), (timer) {
      if (mounted) {
        setState(() {
          final diff = widget.expiresAt.difference(DateTime.now());
          if (diff.isNegative) {
            _remaining = Duration.zero;
            timer.cancel();
          } else {
            _remaining = diff;
          }
        });
      }
    });

    // Supabase Realtime Listener for Sub-50ms Payment Confirmation
    _channel = Supabase.instance.client.channel('order:${widget.orderId}');
    _channel.onBroadcast(
      event: 'PAYMENT_CONFIRMED',
      callback: (payload) {
        // Payment success received from backend
        if (mounted) {
          Navigator.of(context).pop(true); // Return success to checkout flow
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(
              content: Text('Payment Confirmed! Your order is processing.'),
              backgroundColor: Colors.black,
            ),
          );
        }
      },
    ).subscribe();
  }

  @override
  void dispose() {
    _countdownTimer.cancel();
    Supabase.instance.client.removeChannel(_channel);
    super.dispose();
  }

  Future<void> _openBakongApp() async {
    if (widget.deepLink != null && widget.deepLink!.isNotEmpty) {
      final uri = Uri.parse(widget.deepLink!);
      if (await canLaunchUrl(uri)) {
        await launchUrl(uri, mode: LaunchMode.externalApplication);
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final minutes = _remaining.inMinutes.remainder(60).toString().padLeft(2, '0');
    final seconds = _remaining.inSeconds.remainder(60).toString().padLeft(2, '0');

    return Container(
      padding: const EdgeInsets.all(24),
      decoration: const BoxDecoration(
        color: Colors.white,
        borderRadius: BorderRadius.vertical(top: Radius.circular(24)),
      ),
      child: Column(
        mainAxisSize: MainAxisSize.min,
        children: [
          // Bakong KHQR Header
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              const Text(
                'KHQR Payment',
                style: TextStyle(fontSize: 20, fontWeight: FontWeight.bold, letterSpacing: -0.5),
              ),
              Container(
                padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
                decoration: BoxDecoration(
                  color: Colors.red.shade50,
                  borderRadius: BorderRadius.circular(12),
                ),
                child: Row(
                  children: [
                    const Icon(Icons.timer_outlined, size: 14, color: Colors.red),
                    const SizedBox(width: 4),
                    Text('$minutes:$seconds', style: const TextStyle(color: Colors.red, fontWeight: FontWeight.bold)),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 16),

          // Price Display in USD & KHR
          Text(
            '\$${widget.amountUsd.toStringAsFixed(2)}',
            style: const TextStyle(fontSize: 28, fontWeight: FontWeight.bold),
          ),
          Text(
            '(${widget.amountKhr.toString().replaceAllMapped(RegExp(r'(\d{1,3})(?=(\d{3})+(?!\d))'), (m) => '${m[1]},')} KHR)',
            style: TextStyle(fontSize: 14, color: Colors.grey.shade600),
          ),
          const SizedBox(height: 20),

          // QR Code Display
          Container(
            padding: const EdgeInsets.all(16),
            decoration: BoxDecoration(
              color: Colors.white,
              borderRadius: BorderRadius.circular(16),
              border: Border.all(color: Colors.grey.shade300, width: 1.5),
              boxShadow: [
                BoxShadow(color: Colors.black.withOpacity(0.05), blurRadius: 10, offset: const Offset(0, 4)),
              ],
            ),
            child: QrImageView(
              data: widget.qrString,
              version: QrVersions.auto,
              size: 220.0,
            ),
          ),
          const SizedBox(height: 16),
          const Text(
            'Scan with Bakong or any Cambodian Banking App',
            style: TextStyle(fontSize: 12, color: Colors.grey),
          ),
          const SizedBox(height: 20),

          // Deep Link CTA Button
          if (widget.deepLink != null)
            SizedBox(
              width: double.infinity,
              height: 48,
              child: ElevatedButton.icon(
                onPressed: _openBakongApp,
                icon: const Icon(Icons.open_in_new, size: 18),
                label: const Text('Open in Bakong / Banking App'),
                style: ElevatedButton.styleFrom(
                  backgroundColor: Colors.black,
                  foregroundColor: Colors.white,
                  shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(12)),
                ),
              ),
            ),
        ],
      ),
    );
  }
}
```

---

## 5. Migration Checklist

- [ ] **Step 1**: Add `variantId` to [`CartItem`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/models/cart_item.dart).
- [ ] **Step 2**: Replace `ShippingAddress` with the unified `UserAddress` class.
- [ ] **Step 3**: Add `department` and `variants` to [`Product`](file:///d:/Sv23/Flutter/MA/ecormmerce_ma/lib/models/product.dart).
- [ ] **Step 4**: Add `dio: ^5.7.0`, `supabase_flutter: ^2.8.0`, `qr_flutter: ^4.1.0`, and `url_launcher: ^6.3.1` to `pubspec.yaml`.
- [ ] **Step 5**: Integrate `BakongKhqrPaymentSheet` into the checkout bag flow.
- [ ] **Step 6**: Update `MockDataService.addToCart(...)` to accept a `ProductVariant` instead of just color and size strings.
