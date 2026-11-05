# MA E-Commerce: Zero-Dollar ($0.00) University Architecture Guide
**Target**: University Final Year / Capstone / Thesis Project  
**Total Monthly Cost**: **$0.00 (100% FREE)**  
**No Credit Card Traps**: All recommended tools have genuine free tiers or open-source local fallbacks.

---

## 1. The $0.00 Tech Stack Matrix

| Component | Industry Choice | **University Free ($0) Choice** | Why It's Free & Safe |
| :--- | :--- | :--- | :--- |
| **Identity & Auth** | Auth0 / Okta | **Supabase Auth (Free Tier)** | 50,000 Monthly Active Users for free. No credit card required. |
| **Database + PostGIS** | AWS RDS Aurora ($50+/mo) | **Supabase Hosted PostgreSQL** (or Local Docker) | Supabase Free Tier includes 500 MB Postgres with **PostGIS pre-installed**. |
| **Realtime Tracking** | Pusher / PubNub ($49+/mo) | **Supabase Realtime WebSockets** | 200 concurrent real-time channels included in the free tier. |
| **Backend API** | AWS ECS / EKS ($30+/mo) | **Localhost + Cloudflare Tunnel** (or Render Free) | $0. Run Spring Boot on your laptop, expose securely via free Cloudflare Tunnel or Render.com. |
| **Admin Web (React)** | AWS CloudFront / S3 | **Vercel** or **Cloudflare Pages** | 100% free forever for students. Free HTTPS and automatic GitHub deployments. |
| **Maps & Routing** | Google Maps (Needs credit card) | **OpenStreetMap (`flutter_map`) + OSRM** (or Mapbox Free) | **Zero credit card**, zero API keys. 100% open-source road network and polyline calculation. |
| **Product Media** | AWS S3 ($) | **Supabase Storage** | 1 GB file storage included free. |
| **Payment Demo** | Live Stripe / Bank API | **Bakong KHQR (NBC Standard)** | **100% Free**. Zero transaction fees, native KHR/USD support, with an instant demo simulator for defense day. |

---

## 2. Component-by-Component Zero-Dollar Setup

### 2.1 Database & PostGIS: Supabase Free Tier
Instead of managing your own remote server:
1. Create a free account at [supabase.com](https://supabase.com).
2. Create a new project (select Singapore or closest region).
3. Open the **SQL Editor** in the Supabase Dashboard and run:
   ```sql
   CREATE EXTENSION IF NOT EXISTS "postgis";
   CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
   CREATE EXTENSION IF NOT EXISTS "pg_trgm";
   ```
4. Copy & paste the DDL from [`DATABASE_CANONICAL_SCHEMA.md`](DATABASE_CANONICAL_SCHEMA.md) to set up all 20 tables in 10 seconds.
5. Get your JDBC connection string:
   - `jdbc:postgresql://db.[YOUR-PROJECT-REF].supabase.co:5432/postgres`
   - User: `postgres`, Password: `[YOUR-PASSWORD]`
- **Cost**: **$0.00**.

---

### 2.2 Maps & Tracking: OpenStreetMap + OSRM (Zero API Key Trap)

Google Maps requires adding a credit card and can accidentally incur costs if you exceed monthly thresholds. For university projects, the safest, cleanest solution is:

#### 1. Flutter Mobile: Use `flutter_map` (OpenStreetMap)
```yaml
# pubspec.yaml
dependencies:
  flutter_map: ^7.0.2
  latlong2: ^0.9.1
```
- Completely free OpenStreetMap tiles (`https://tile.openstreetmap.org/{z}/{x}/{y}.png`).
- No billing account, no API key, works seamlessly on both Android and iOS.

#### 2. Free Polyline Routing: OSRM Public Server
To draw a real road navigation path between courier and destination:
- Call the free public OSRM endpoint:
  ```http
  GET https://router.project-osrm.org/route/v1/driving/{courier_lng},{courier_lat};{dest_lng},{dest_lat}?overview=full&geometries=geojson
  ```
- Returns the full road-snapped GeoJSON coordinate array with duration and distance in meters.
- **Cost**: **$0.00**.

---

### 2.3 Spring Boot Backend Hosting Options

For university evaluation and thesis defense, you have two $0.00 routes:

#### Option A (Best for Demo Day): Run Localhost + Free Cloudflare Tunnel
During your professor presentation:
1. Run Spring Boot on your laptop (`localhost:8080`).
2. Download [Cloudflare Tunnel (`cloudflared`)](https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/):
   ```bash
   cloudflared tunnel --url http://localhost:8080
   ```
3. Cloudflare gives you an instant, secure public HTTPS URL:
   `https://random-words.trycloudflare.com` $\rightarrow$ routes to your laptop!
4. Point your Flutter mobile app and React admin dashboard to that URL.
- **Why this is unbeatable for Uni**:
  - Zero lag (runs directly on your machine).
  - No deployment headaches or server timeouts.
  - Zero credit cards or subscriptions.

#### Option B: Deploy to Render.com (Cloud Free Tier)
1. Push your Spring Boot project to GitHub.
2. Link repository to [Render.com](https://render.com) (Web Service).
3. Select "Free Instance" (512 MB RAM).
- *Note*: Free instances spin down after 15 minutes of inactivity and take ~45 seconds to wake up on the first request.

---

### 2.4 React 19 Admin Dashboard: Vercel or Cloudflare Pages
1. Push your React project to GitHub.
2. Go to [Vercel](https://vercel.com) or [Cloudflare Pages](https://pages.cloudflare.com).
3. Import your GitHub repository.
4. Set build command: `npm run build`, output directory: `dist`.
5. Add Environment Variables:
   - `VITE_API_BASE_URL`: Your backend URL.
   - `VITE_SUPABASE_URL`: Your Supabase URL.
   - `VITE_SUPABASE_ANON_KEY`: Your Supabase Anon Key.
6. Deploy! You get a free domain like `https://ma-admin.vercel.app` with free SSL.
- **Cost**: **$0.00**.

---

### 2.5 Real-Time Tracking Flow (100% Free on Supabase)

Because you are using Supabase Realtime Broadcast:
```
Courier Phone (GPS)  ──>  Supabase Realtime Channel (WebSocket)  ──>  Customer Flutter App & Admin React
```
- Free tier allows **200 simultaneous concurrent connections** and **2,000,000 messages/month**.
- A 15-minute live delivery demonstration with 20 students watching simultaneously uses under 0.05% of the free monthly allowance.
- **Cost**: **$0.00**.

---

### 2.6 Bakong KHQR Payment & Defense Day Simulator

Bakong KHQR is the National Bank of Cambodia's public infrastructure. It charges **zero setup fees** and **zero transaction fees**.

#### Defense / Presentation Day Guarantee:
During your university thesis defense, Wi-Fi or live bank servers can sometimes be slow. To ensure your live demonstration is **100% fail-proof**:
1. When the customer checks out on Flutter, a valid EMVCo dynamic KHQR code appears with amount in USD and KHR.
2. During the presentation, you can either:
   - **Option A (Real Scan)**: Scan with a real mobile banking app (ABA, Bakong, Wing).
   - **Option B (Simulator Trigger)**: Run this curl command from your terminal:
     ```bash
     curl -X POST http://localhost:8080/api/v1/test/simulate-bakong-payment/{orderId}
     ```
   - In under 50ms, Supabase Realtime alerts the Flutter phone and the app transitions to "Payment Successful! 🎉", thrilling your evaluation committee!

---

## 3. Total Cost Breakdown Summary

| Item | Monthly Cost | Setup Cost | Card Required? |
| :--- | :---: | :---: | :---: |
| Supabase Auth + Postgres + PostGIS + Realtime | $0.00 | $0.00 | ❌ NO |
| Vercel Hosting (React Admin Portal) | $0.00 | $0.00 | ❌ NO |
| Cloudflare Tunnel / Render (Spring Boot) | $0.00 | $0.00 | ❌ NO |
| OpenStreetMap & OSRM Routing | $0.00 | $0.00 | ❌ NO |
| Bakong KHQR Integration & Simulator | $0.00 | $0.00 | ❌ NO |
| Android APK Distribution | $0.00 | $0.00 | ❌ NO |
| **TOTAL** | **$0.00** | **$0.00** | **No Risk** |
