# MA E-Commerce: Real-Time Map Tracking & Geolocation Engine
**Ecosystem**: Flutter (Customer & Driver) + Supabase Realtime + Spring Boot 3.x + PostGIS + Google Maps / Mapbox

> [!NOTE]
> **Database Schema**: This document references the canonical schema defined in [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md). All table definitions, columns, and constraints are authoritative only in that file.

---

## 1. System Overview & The Real-Time Problem

In high-touch mobile commerce, tracking high-value fashion deliveries requires:
1. **Sub-second Location Updates**: Customers expect Uber/DoorDash-style fluid vehicle motion.
2. **Battery Efficiency**: Driver phones must not overheat or drain within 2 hours.
3. **Low Backend Load**: Pushing GPS updates at 1-2 Hz from hundreds of drivers directly through a standard REST backend will exhaust connection pools.
4. **Resilient Network Handling**: Tunnel/basement disconnects must gracefully reconnect and interpolate gaps without marker snapping or teleportation.

```mermaid
sequenceDiagram
    autonumber
    actor Driver as Courier App (Flutter)
    participant Supa as Supabase Realtime (WebSocket Broadcast)
    actor Customer as Customer App (Flutter)
    actor Admin as React Admin Portal
    participant Spring as Spring Boot Core Backend
    participant PostGIS as PostgreSQL (PostGIS)

    Note over Driver, Customer: Step 1: Order Enters "DISPATCHED"
    Spring->>PostGIS: Update Order Status -> 'DISPATCHED'
    Spring->>Supa: Publish event { type: 'ORDER_DISPATCHED', orderId: '123' }
    Supa-->>Customer: Notification: Courier is on the way!

    Note over Driver, Supabase: Step 2: Live Low-Latency Telemetry Stream
    Customer->>Supa: Join channel `tracking:order:123`
    Admin->>Supa: Join channel `tracking:order:123`
    Driver->>Supa: Join channel `tracking:order:123`

    loop Broadcast every 2-3 seconds
        Driver->>Supa: Broadcast { lat, lng, bearing, speed, accuracy }
        Supa-->>Customer: Broadcast Event (Lat: 11.556, Lng: 104.928)
        Supa-->>Admin: Broadcast Event
        Customer->>Customer: Smooth animate vehicle marker & recalculate ETA
    end

    Note over Driver, Spring: Step 3: Checkpoint Persistence (Every 30s)
    Driver->>Spring: POST /api/v1/courier/location-checkpoint
    Spring->>PostGIS: INSERT INTO delivery_tracking_logs (ST_MakePoint)

    Note over Driver, Customer: Step 4: Final Delivery Handover
    Driver->>Spring: POST /api/v1/courier/orders/123/complete
    Spring->>PostGIS: Update Order Status -> 'DELIVERED'
    Spring->>Supa: Broadcast { type: 'ORDER_DELIVERED' }
    Supa-->>Customer: Show Delivery Confirmation Modal & Review
```

---

## 2. Telemetry Packet Schema

The broadcast packet payload sent over Supabase Realtime WebSocket:

```json
{
  "orderId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
  "courierId": "7d9b9a22-3849-491a-912a-89a194bcba12",
  "latitude": 11.556421,
  "longitude": 104.928214,
  "bearing": 142.5,
  "speed": 24.8,
  "accuracy": 4.2,
  "timestamp": 1730709000120
}
```

- `bearing`: Direction angle in degrees (`0.0` = North, `90.0` = East, `180.0` = South, `270.0` = West) for rotating the vehicle icon smoothly.
- `accuracy`: Horizontal GPS accuracy in meters. Packets with `accuracy > 25.0` meters are discarded by clients to prevent erratic jumps.

---

## 3. Flutter Customer Implementation (`OrderTrackingScreen.dart`)

### 3.1 Smooth Marker Animation & Bearing Interpolation

When raw coordinates arrive every 2-3 seconds, snapping the marker instantly causes a jarring visual glitch. Flutter uses an `AnimationController` and linear spherical interpolation (`lerp`) to smoothly glide the vehicle marker across the road.

```dart
import 'dart:math' as math;
import 'package:flutter/material.dart';
import 'package:google_maps_flutter/google_maps_flutter.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

class OrderTrackingScreen extends StatefulWidget {
  final String orderId;
  final LatLng storeLocation;
  final LatLng destinationLocation;

  const OrderTrackingScreen({
    super.key,
    required this.orderId,
    required this.storeLocation,
    required this.destinationLocation,
  });

  @override
  State<OrderTrackingScreen> createState() => _OrderTrackingScreenState();
}

class _OrderTrackingScreenState extends State<OrderTrackingScreen>
    with SingleTickerProviderStateMixin {
  late GoogleMapController _mapController;
  late RealtimeChannel _channel;
  
  // Marker Positions
  LatLng _prevPosition = const LatLng(0, 0);
  LatLng _targetPosition = const LatLng(0, 0);
  double _currentBearing = 0.0;
  double _targetBearing = 0.0;

  late AnimationController _animController;
  late Animation<double> _anim;
  final Map<MarkerId, Marker> _markers = {};
  final Set<Polyline> _polylines = {};

  @override
  void initState() {
    super.initState();
    _prevPosition = widget.storeLocation;
    _targetPosition = widget.storeLocation;

    _animController = AnimationController(
      vsync: this,
      duration: const Duration(milliseconds: 2000),
    );

    _anim = CurvedAnimation(parent: _animController, curve: Curves.linear)
      ..addListener(() {
        final double t = _anim.value;
        final double currentLat = _prevPosition.latitude + (_targetPosition.latitude - _prevPosition.latitude) * t;
        final double currentLng = _prevPosition.longitude + (_targetPosition.longitude - _prevPosition.longitude) * t;
        final double bearing = _currentBearing + (_targetBearing - _currentBearing) * t;

        setState(() {
          _markers[const MarkerId('courier')] = Marker(
            markerId: const MarkerId('courier'),
            position: LatLng(currentLat, currentLng),
            rotation: bearing,
            flat: true,
            anchor: const Offset(0.5, 0.5),
            icon: BitmapDescriptor.defaultMarkerWithHue(BitmapDescriptor.hueAzure),
          );
        });
      });

    _setupStaticMarkers();
    _subscribeToLiveTracking();
  }

  void _setupStaticMarkers() {
    _markers[const MarkerId('destination')] = Marker(
      markerId: const MarkerId('destination'),
      position: widget.destinationLocation,
      icon: BitmapDescriptor.defaultMarkerWithHue(BitmapDescriptor.hueRed),
    );
  }

  void _subscribeToLiveTracking() {
    _channel = Supabase.instance.client.channel('tracking:order:${widget.orderId}');

    _channel.onBroadcast(
      event: 'location_update',
      callback: (payload) {
        final double lat = (payload['latitude'] as num).toDouble();
        final double lng = (payload['longitude'] as num).toDouble();
        final double bearing = (payload['bearing'] as num?)?.toDouble() ?? 0.0;
        final double accuracy = (payload['accuracy'] as num?)?.toDouble() ?? 10.0;

        // Discard poor GPS readings
        if (accuracy > 30.0) return;

        _prevPosition = _markers[const MarkerId('courier')]?.position ?? _prevPosition;
        _targetPosition = LatLng(lat, lng);
        _currentBearing = _markers[const MarkerId('courier')]?.rotation ?? 0.0;
        _targetBearing = bearing;

        _animController.reset();
        _animController.forward();
      },
    ).subscribe();
  }

  @override
  void dispose() {
    Supabase.instance.client.removeChannel(_channel);
    _animController.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: Text('Order #${widget.orderId.substring(0, 8)} Tracking'),
        backgroundColor: Colors.black,
      ),
      body: GoogleMap(
        initialCameraPosition: CameraPosition(target: widget.storeLocation, zoom: 14),
        onMapCreated: (ctrl) => _mapController = ctrl,
        markers: Set<Marker>.of(_markers.values),
        polylines: _polylines,
        myLocationEnabled: false,
        zoomControlsEnabled: false,
      ),
    );
  }
}
```

---

## 4. Courier Driver Location Publisher (Flutter Background Service)

For the courier app, GPS coordinates are gathered using `geolocator`:
```dart
import 'dart:async';
import 'package:geolocator/geolocator.dart';
import 'package:supabase_flutter/supabase_flutter.dart';

class CourierTrackingService {
  StreamSubscription<Position>? _positionStream;
  final String orderId;
  final String courierId;
  late RealtimeChannel _channel;

  CourierTrackingService({required this.orderId, required this.courierId});

  Future<void> startBroadcasting() async {
    _channel = Supabase.instance.client.channel('tracking:order:$orderId');
    await _channel.subscribe();

    const LocationSettings settings = LocationSettings(
      accuracy: LocationAccuracy.high,
      distanceFilter: 5, // Triggers only when courier moved >= 5 meters
    );

    _positionStream = Geolocator.getPositionStream(locationSettings: settings).listen((Position pos) {
      // 1. Broadcast over Supabase Realtime WebSocket (Sub-50ms)
      _channel.sendBroadcastMessage(
        event: 'location_update',
        payload: {
          'orderId': orderId,
          'courierId': courierId,
          'latitude': pos.latitude,
          'longitude': pos.longitude,
          'bearing': pos.heading,
          'speed': pos.speed,
          'accuracy': pos.accuracy,
          'timestamp': DateTime.now().millisecondsSinceEpoch,
        },
      );
    });
  }

  void stopBroadcasting() {
    _positionStream?.cancel();
    Supabase.instance.client.removeChannel(_channel);
  }
}
```

---

## 5. Route Polyline Generation & Dynamic ETA

1. When an order transitions to `OUT_FOR_DELIVERY`, the Spring Boot backend queries **Mapbox Directions API** or **OSRM (Open Source Routing Machine)**.
2. The endpoint returns an encoded polyline string (e.g. `_p~iF~ps|U_ulLnnqC_mqN...`).
3. Flutter decodes the polyline using `flutter_polyline_points` and renders a clean road-snapped polyline between the driver and customer destination.
4. When remaining distance is under 200 meters (`ST_DWithin < 200`), an automatic trigger fires a push notification: *"Your courier is arriving now!"*.
