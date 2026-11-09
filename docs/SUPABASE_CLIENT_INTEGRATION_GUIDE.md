# Client Integration Guide: Flutter & Web Frontend Handshake with Supabase & Spring Boot

**Project**: MA Luxury E-Commerce Platform  
**Target Clients**: 
- Flutter Mobile App (Customer Shopper & Courier Delivery)
- Web Admin Portal (Angular / React)
**Target Backend**: Spring Boot 4.1.2 + Supabase (Dual-Power Architecture)  
**Document Version**: 1.0.0  

---

## 1. Architectural Handshake Overview

Under the **Dual-Power Architecture**, client applications interact with two specialized backend systems:

```
                      +---------------------------------------+
                      |         CLIENT APPLICATION            |
                      |   (Flutter Customer / Courier / Web)  |
                      +---------------------------------------+
                                  /               \
            Direct High-Throughput                 ACID Transactional
              Media & Telemetry                         Endpoints
                            /                           \
                           v                             v
             +---------------------------+  Bearer JWT  +--------------------------+
             |       SUPABASE CLOUD      | -----------> |    SPRING BOOT ENGINE    |
             |                           |              |                          |
             | * Supabase Auth (GoTrue)  |              | * /api/v1/checkout/*     |
             | * Realtime WebSockets     |              | * /api/v1/orders/*       |
             | * Storage CDN (S3)        |              | * /api/v1/payments/*     |
             +---------------------------+              +--------------------------+
```

### Golden Rule for Client Developers
- **DO use Supabase** for: Sign in, Sign up, Social Auth, direct image uploads (Storage), and sub-second courier live GPS map animation (Realtime WebSockets).
- **DO NOT query Supabase PostgREST for writes**: Direct table inserts/updates (`supabase.from('orders').insert(...)`) will be rejected by database Row-Level Security (`403 Forbidden`). All checkout, cart mutations, payments, and order state updates MUST call Spring Boot REST APIs (`POST /api/v1/*`).

---

## 2. Flutter Mobile SDK Integration

### 2.1 Dependencies (`pubspec.yaml`)
```yaml
dependencies:
  flutter:
    sdk: flutter
  supabase_flutter: ^2.8.0
  http: ^1.2.0
```

### 2.2 Global Initialization (`main.dart`)
```dart
import 'package:flutter/material.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();

  await Supabase.initialize(
    url: const String.fromEnvironment(
      'SUPABASE_URL', 
      defaultValue: 'http://localhost:54321', // Local CLI Kong gateway
    ),
    anonKey: const String.fromEnvironment(
      'SUPABASE_ANON_KEY',
      defaultValue: 'eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...',
    ),
  );

  runApp(const MyApp());
}

final supabase = Supabase.instance.client;
```

---

## 3. Authentication & Authenticated Spring Boot API Calls

### 3.1 Customer / Courier Sign In
```dart
Future<AuthResponse> signInWithEmail(String email, String password) async {
  final response = await supabase.auth.signInWithPassword(
    email: email,
    password: password,
  );
  return response;
}
```

### 3.2 Calling Spring Boot with Supabase JWT Bearer Token
When making requests to Spring Boot (`http://localhost:8080/api/v1/*`), attach the active Supabase `access_token` in the `Authorization` header:

```dart
import 'dart:convert';
import 'package:http/http.dart' as http;

Future<Map<String, dynamic>> placeOrder(Map<String, dynamic> orderPayload) async {
  final session = supabase.auth.currentSession;
  if (session == null) {
    throw Exception('User is not authenticated');
  }

  final response = await http.post(
    Uri.parse('http://localhost:8080/api/v1/checkout/orders'),
    headers: {
      'Content-Type': 'application/json',
      'Authorization': 'Bearer ${session.accessToken}',
    },
    body: jsonEncode(orderPayload),
  );

  if (response.statusCode >= 200 && response.statusCode < 300) {
    return jsonDecode(response.body);
  } else {
    throw Exception('Failed to place order: ${response.statusCode} ${response.body}');
  }
}
```

---

## 4. Supabase Storage: Direct Client Media Upload

Binary uploads bypass Spring Boot to prevent application server bandwidth saturation.

### 4.1 Web Admin: Uploading Product Images to `catalog-media`
```javascript
// Web Admin Portal (TypeScript / JS)
import { createClient } from '@supabase/supabase-js';

const supabase = createClient(SUPABASE_URL, SUPABASE_ANON_KEY);

async function uploadProductImage(productId, file) {
  const filePath = `products/${productId}/${Date.now()}_${file.name}`;
  
  // 1. Direct upload to public bucket
  const { data, error } = await supabase.storage
    .from('catalog-media')
    .upload(filePath, file, { contentType: file.type });

  if (error) throw error;

  // 2. Obtain Public CDN URL
  const { data: { publicUrl } } = supabase.storage
    .from('catalog-media')
    .getPublicUrl(filePath);

  // 3. Register image record in Spring Boot
  await fetch(`http://localhost:8080/api/v1/admin/products/${productId}/images`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Authorization': `Bearer ${supabase.auth.getSession().data.session.access_token}`,
    },
    body: JSON.stringify({
      imageUrl: publicUrl,
      isPrimary: true,
      displayOrder: 1,
    }),
  });

  return publicUrl;
}
```

### 4.2 Courier App: Uploading Delivery Proof to `delivery-proofs`
```dart
// Flutter Courier App
import 'dart:io';

Future<void> submitDeliveryProof(String orderId, File imageFile) async {
  final fileName = 'order_${orderId}/${DateTime.now().millisecondsSinceEpoch}.jpg';
  
  // 1. Upload directly to private bucket
  final imageBytes = await imageFile.readAsBytes();
  await supabase.storage
      .from('delivery-proofs')
      .uploadBinary(fileName, imageBytes);

  // 2. Submit completion to Spring Boot with asset storage path
  final session = supabase.auth.currentSession!;
  final response = await http.post(
    Uri.parse('http://localhost:8080/api/v1/courier/orders/$orderId/complete'),
    headers: {
      'Content-Type': 'application/json',
      'Authorization': 'Bearer ${session.accessToken}',
    },
    body: jsonEncode({
      'proofAssetPath': fileName,
      'deliveredAt': DateTime.now().toIso8601String(),
    }),
  );

  if (response.statusCode != 200) {
    throw Exception('Failed to complete order: ${response.body}');
  }
}
```

---

## 5. Live Courier Map Tracking (Realtime WebSockets)

### 5.1 Courier App: High-Frequency GPS Broadcast (Every 1–3 Seconds)
The courier streams real-time coordinates over WebSockets for instant map rendering:

```dart
// Flutter Courier Tracking Streamer
import 'dart:async';
import 'package:supabase_flutter/supabase_flutter.dart';

class CourierTrackingService {
  RealtimeChannel? _trackingChannel;
  Timer? _checkpointTimer;

  void startTrackingOrder(String orderId) {
    // 1. Connect to private Realtime channel
    _trackingChannel = supabase.channel(
      'tracking:order:$orderId',
      opts: const RealtimeChannelConfig(private: true),
    );

    _trackingChannel!.subscribe((status, error) {
      if (status == RealtimeSubscribeStatus.subscribed) {
        print('Connected to live tracking channel');
      }
    });

    // 2. Send 30s durable checkpoints to Spring Boot for audit persistence
    _checkpointTimer = Timer.periodic(const Duration(seconds: 30), (_) {
      _sendDurableCheckpoint(orderId);
    });
  }

  // Stream low-latency ephemeral coordinates (1-3s)
  void broadcastLocation({
    required String orderId,
    required double lat,
    required double lng,
    required double bearing,
    required double speedKmh,
  }) {
    _trackingChannel?.sendBroadcastMessage(
      event: 'location_update',
      payload: {
        'orderId': orderId,
        'lat': lat,
        'lng': lng,
        'bearing': bearing,
        'speed': speedKmh,
        'timestamp': DateTime.now().millisecondsSinceEpoch,
      },
    );
  }

  Future<void> _sendDurableCheckpoint(String orderId) async {
    // Calls Spring Boot POST /api/v1/courier/location-checkpoint
  }

  void stopTracking() {
    _checkpointTimer?.cancel();
    _trackingChannel?.unsubscribe();
  }
}
```

### 5.2 Customer App: Live Map Marker Animation
The customer app subscribes to the private channel and receives smooth coordinate updates without polling Spring Boot:

```dart
// Flutter Customer Map Listener
class CustomerMapTrackingController {
  RealtimeChannel? _channel;

  void listenToCourier(String orderId, Function(double lat, double lng, double bearing) onLocation) {
    _channel = supabase.channel(
      'tracking:order:$orderId',
      opts: const RealtimeChannelConfig(private: true),
    );

    _channel!.onBroadcast(
      event: 'location_update',
      callback: (payload) {
        final double lat = (payload['lat'] as num).toDouble();
        final double lng = (payload['lng'] as num).toDouble();
        final double bearing = (payload['bearing'] as num).toDouble();

        // Feed to Google Maps / Mapbox marker animator
        onLocation(lat, lng, bearing);
      },
    ).subscribe();
  }

  void dispose() {
    _channel?.unsubscribe();
  }
}
```

---

## 6. Local Development Test Personas

When testing locally with the local Supabase stack, use these pre-seeded accounts:

| Role | Email | Password | Intended Test Function |
|---|---|---|---|
| `ADMIN` | `admin@ma-luxury.com` | `password123` | Product catalog media upload & admin operations |
| `COURIER` | `courier@ma-luxury.com` | `password123` | Realtime GPS streaming & delivery proof upload |
| `CUSTOMER` | `customer@ma-luxury.com` | `password123` | Cart, order checkout & live tracking listener |
