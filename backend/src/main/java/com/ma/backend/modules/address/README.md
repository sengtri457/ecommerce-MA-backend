# User Address API

The address API manages saved addresses for the signed-in user. All routes use the `/api/v1/address` base path.

## Authentication

Run the backend in `supabase-jwt` security mode and send `Authorization: Bearer <access-token>` on every request. The token must belong to an active application user. The service reads the user ID from the JWT. Local `dev-basic` authentication cannot supply the JWT identity this module requires.

## Endpoints

| Method | Path | Request body | Success | Behavior |
| --- | --- | --- | --- | --- |
| `POST` | `/api/v1/address` | Address JSON | `201 Created` with an address | Creates an address. The first address automatically becomes the default. For later addresses, send `isDefault: true` to make the new address the default. |
| `GET` | `/api/v1/address` | None | `200 OK` with an array | Lists the signed-in user's addresses. Returns `payload: []` when the user has none. |
| `GET` | `/api/v1/address/{addressId}` | None | `200 OK` with an address | Retrieves one address owned by the signed-in user. |
| `PUT` | `/api/v1/address/{addressId}` | Address JSON | `200 OK` with an address | Updates the address. Send all required fields. Omitting `postalCode` or the coordinate pair clears those values. Send `isDefault: true` to request that this address become the default. Omit `isDefault` or send `false` to preserve its current default status. |
| `PATCH` | `/api/v1/address/{addressId}/default` | None | `204 No Content` | Sets this address as the default and clears the previous default. Repeating the request for the current default also returns `204`. |
| `DELETE` | `/api/v1/address/{addressId}` | None | `204 No Content` | Deletes a saved address. To delete the current default, first set another address as the default. |

`addressId` is a UUID. Both `204` responses have an empty body.

## Request body

Send `Content-Type: application/json` for `POST` and `PUT`.

| Field | Type | Required | Validation |
| --- | --- | --- | --- |
| `label` | String | Yes | Nonblank, at most 50 characters |
| `recipientName` | String | Yes | Nonblank, at most 100 characters |
| `phone` | String | Yes | Nonblank, at most 30 characters |
| `street` | String | Yes | Nonblank |
| `city` | String | Yes | Nonblank, at most 100 characters |
| `country` | String | Yes | Nonblank, at most 100 characters |
| `postalCode` | String | No | At most 20 characters |
| `isDefault` | Boolean | No | Use `true` to request default status |
| `latitude` | Number | No | From `-90` to `90`, inclusive |
| `longitude` | Number | No | From `-180` to `180`, inclusive |

Supply both coordinates to save a location. The service stores no location when either coordinate is missing or `null`.

Example `POST` body

```json
{
  "label": "Home",
  "recipientName": "Example Recipient",
  "phone": "+855 12 345 678",
  "street": "12 Example Street",
  "city": "Phnom Penh",
  "country": "Cambodia",
  "postalCode": "120101",
  "isDefault": true,
  "latitude": 11.5564,
  "longitude": 104.9282
}
```

## Success response

Responses with a body use the standard `statusCode`, `message`, `timestamp`, and `payload` envelope. The list endpoint returns an array of address objects in `payload`. The response uses `default` for the Boolean property. Requests use `isDefault`.

Example `201 Created` response

```json
{
  "statusCode": 201,
  "message": "Address created successfully",
  "timestamp": "2026-12-08T15:30:00",
  "payload": {
    "id": "8d1eb195-6a47-4e13-9cd9-e639a5a76f6c",
    "label": "Home",
    "recipientName": "Example Recipient",
    "phone": "+855 12 345 678",
    "street": "12 Example Street",
    "city": "Phnom Penh",
    "country": "Cambodia",
    "postalCode": "120101",
    "latitude": 11.5564,
    "longitude": 104.9282,
    "default": true,
    "createdAt": "2026-12-08T08:30:00Z"
  }
}
```

## Common errors

| Status | When it occurs |
| --- | --- |
| `400 Bad Request` | A request field fails validation or `addressId` is an invalid UUID. Field validation errors include a `details` map keyed by field name. |
| `401 Unauthorized` | The bearer token is missing or rejected. |
| `404 Not Found` | The address does not exist or belongs to another user. |
| `409 Conflict` | The user tries to delete their current default address. |
