# Recommendation Module

Provides hybrid SQL-scored product recommendations with Caffeine in-memory caching and lightweight view/engagement tracking.

## Endpoints

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| `GET` | `/api/v1/recommendations/for-you` | Optional | Personalized `HOME_FOR_YOU` feed with cold-start trending fallback |
| `GET` | `/api/v1/recommendations/products/{productId}/similar` | Optional | `PRODUCT_SIMILAR` ("Style with") items with subcategory diversity cap |
| `GET` | `/api/v1/recommendations/cart-cross-sell` | Optional | `BAG_CROSS_SELL` cross-sell items for active bag or guest seeds |
| `POST` | `/api/v1/recommendations/views` | Required | Atomic upsert for authenticated user product view history |
| `POST` | `/api/v1/recommendations/events` | Optional | Fire-and-forget `IMPRESSION`, `CLICK`, and `ADD_TO_BAG` telemetry |
