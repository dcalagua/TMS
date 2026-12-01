# Carrier App API v1 (driver app)

**Audience:** the developer of the native Android driver app. **Status:** v1, implemented on branch
`feat/driver-app-parity` (migration V82) on top of the carrier portal (ADR-018, V57; V70 addendum;
ADR-019). The web portal (`frontend/tms-web/src/pages/portal`) is a client of exactly these endpoints;
nothing below is web-only.

TMS stays the source of truth: the app reads and writes through the Spring Boot API only. It never
talks to the database or to Supabase Storage directly; Supabase is used **only for sign-in**.

---

## 1. Conventions

### 1.1 Base URL and headers

```
Base:            https://<tms-api-host>/api/v1
Authorization:   Bearer <Supabase access token (JWT)>
X-Company-Id:    <uuid of the company, from GET /api/v1/me>
Idempotency-Key: <client-generated, 1..128 chars; UUID v4 recommended>   (every write)
Accept:          application/json
```

* **Auth.** Sign in with Supabase Auth (email/password or the method the tenant uses) and send the
  access token as a bearer. Refresh it with the Supabase SDK before it expires; a `401` means refresh
  and retry. No cookies, no sessions: every request is self-contained.
* **Who may call.** A user whose membership in the company has a `carrier_id` and the role
  `CARRIER_OPERATOR`. The carrier is resolved **server-side** from the membership, never from the
  request. Permissions used here: `portal.trip:read` (reads), `portal.stop:execute` (stop actions,
  incidents, chat, load check, location proposals, the driver assistant §7b), `portal.delivery:report` (delivery result + POD).
* **Bootstrap.** `GET /api/v1/me` returns the user, their companies and the permissions per company.
  Pick the company whose membership carries the carrier; send its id as `X-Company-Id`.
* **Times** are ISO-8601 with offset (`2026-12-01T08:15:00-05:00` or `...Z`). Every write that
  happened "at a time" accepts the **phone's** time of the tap (`occurredAt`, `sentAt`,
  `checkedAt`, `capturedAt`, `deliveredAt`): send the time the driver pressed the button, not the
  time of the sync. The server clamps future times to its own clock (stop actions refuse a time more
  than the allowed skew in the future).
* **Files** go as `multipart/form-data` parts. Accepted media types: `image/jpeg`, `image/png`,
  `image/webp` (the deployment may also accept `application/pdf`); max **5 MB per file** by default
  (`TMS_EVIDENCE_MAX_FILE_SIZE`), 32 MB per request. Downscale photos on the phone (the web portal
  uses a 1600 px long edge, JPEG 0.8). Nothing is ever exposed by URL: files are downloaded through
  the authenticated endpoints below.

### 1.2 Errors (RFC 9457, `application/problem+json`)

Every failure has the same shape:

```json
{
  "type": "urn:tms:problem:conflict",
  "title": "Conflicting request",
  "status": 409,
  "detail": "Confirm the load of trip SH-000123 before starting its stops.",
  "instance": "/api/v1/portal/trips/6f0.../stops/91c.../arrive",
  "code": "conflict",
  "timestamp": "2026-12-01T13:15:02.117Z",
  "correlationId": "8f2c1d40-3b6e-4a11-9c77-52b0d9a1e004"
}
```

Branch on `status` and `code`, show `detail` to the driver (English today; the web portal maps it).

| HTTP | `code` | Meaning for the app | Retry? |
|---|---|---|---|
| 400 | `malformed-request` / `validation-failed` | The request breaks a rule (missing field, too long, bad coordinates, photos not stored on this deployment). | **No.** Mark the queued item failed and show `detail`. |
| 401 | `unauthenticated` / `invalid-token` | Token missing/expired. | Pause the queue, refresh the token, then resume. |
| 403 | `access-denied`, `company-scope-forbidden`, `principal-not-provisioned` | Not a carrier user / lacks the permission / not a member of `X-Company-Id`. | No. |
| 404 | `resource-not-found` | The trip is not one of **your carrier's dispatched** trips (same answer for "does not exist"), or the stop/order/message is not on it. | No. |
| 409 | `conflict` | State does not allow it (trip not `IN_TRANSIT`, stop not reached, load already confirmed, load check required first, proposal already reviewed). | No. |
| 409 | `idempotency-key-reused` | The same key was used for a **different** action/target. Client bug: generate a new key. | No. |
| 413 | `payload-too-large` | File over the limit. | No. |
| 423 | `tenant-suspended` | The tenant is suspended: writes refused, reads still work. | Later. |
| 5xx / no response | `internal-error`, `storage-unavailable`, ... | Server or network trouble. | **Yes**, same key, exponential back-off (the web portal uses 5 s, 10 s, 20 s ... up to 5 min). |

### 1.3 Idempotency and offline replay (the contract that makes offline safe)

* Generate **one key per user intent** (when the driver opens the form / taps the button), persist it
  with the queued request, and reuse it on **every** retry of that request.
* A replay with the same key and the same target is answered `200` with the current state and
  **records nothing new** (no second event, message, check, proposal, notification or webhook).
* The same key with another target/action is `409 idempotency-key-reused`.
* Keys are unique per (company, user): two drivers can never collide.
* **Ordering.** Send the queued writes of one trip **in the order they were made, one at a time**:
  the load check before the arrival at the first stop, the arrival before the delivery of that stop,
  a chat message after whatever preceded it. Do not let a later item of the same trip overtake an
  earlier one that is still pending; items of different trips are independent. If something of the
  trip is still queued, queue the new action too even if the network is back.
* Keep photos/signatures as files in the queue (the web portal keeps them as blobs in IndexedDB) so a
  replay re-sends the same bytes.

### 1.4 Reads offline

`GET` responses can be cached per (user, company, path) and shown with their age when there is no
signal. Wipe the cache and the queue when the user signs out or another user signs in on the device.

---

## 2. Trips (existing, ADR-018 / V70 - relied on)

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/portal/trips?days=14&pendingOnly=false` | `portal.trip:read` | My carrier's dispatched trips, newest first (`days` 1..90). |
| GET | `/portal/trips/{tripId}` | `portal.trip:read` | One trip: stops in sequence, each with `executionStatus`, `allowedExecutionTransitions`, contact, `latitude/longitude`, `orders` (with `lines` and the recorded `delivery`) and `documents`; plus `incidents`, `evidenceEnabled` and (ADR-037, additive) `routeChange` - `{changedAt, source, baselineKm, resultKm}` when the office reordered the stops after departure, else null: show «La oficina reordenó tus paradas» and keep following `stops`, which already come in the new order. |
| POST | `/portal/trips/{tripId}/stops/{stopId}/arrive` | `portal.stop:execute` | JSON `{"occurredAt": "...", "notes": null, "latitude": -12.05, "longitude": -77.04}` (position optional, both or neither). |
| POST | `/portal/trips/{tripId}/stops/{stopId}/service` | `portal.stop:execute` | `{"occurredAt": "..."}` |
| POST | `/portal/trips/{tripId}/stops/{stopId}/complete` | `portal.stop:execute` | `{"occurredAt": "..."}` |
| POST | `/portal/trips/{tripId}/stops/{stopId}/fail` | `portal.stop:execute` | `{"occurredAt": "...", "exceptionType": "CUSTOMER_CLOSED", "notes": "..."}` |
| POST | `/portal/trips/{tripId}/incidents` | `portal.stop:execute` | `{"tripStopId": null, "exceptionType": "TRAFFIC_DELAY", "occurredAt": "...", "notes": "..."}` |
| POST (multipart) | `/portal/trips/{tripId}/documents/{documentId}/report` | `portal.document:report` | Document delivery (ADR-018): `status`, `reasonCode`, `remark`, `reportedAt`, `photos[]`, `signature`. |

Stop actions and deliveries are accepted only while the trip is `IN_TRANSIT` (`409` otherwise), and
only the transitions in `allowedExecutionTransitions`. They all answer with the whole portal trip
(same shape as `GET /portal/trips/{tripId}`), so the app can replace its cached copy.

**V82:** with the company's load check `REQUIRED`, the four stop actions answer
`409 conflict` ("Confirm the load of trip ... before starting its stops.") until the load check of
section 4 exists. Read the mode from `GET .../load-check` and gate the UI.

---

## 3. Proof of delivery (existing, V70 - relied on)

### 3.1 Record the delivery of one order at a stop, with photos and signature

`POST /portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/delivery` -
`multipart/form-data`, permission `portal.delivery:report`, header `Idempotency-Key`.

| Part | Type | Rule |
|---|---|---|
| `result` | text | `DELIVERED`, `PARTIAL`, `REJECTED`, `FAILED`, `NOT_ATTEMPTED`. Required. |
| `deliveredAt` | ISO-8601 | When it happened; defaults to now; ignored for `NOT_ATTEMPTED`. |
| `receiverName` | text ≤120 | Who received (results with a receiver). |
| `receiverDocument` | text ≤60 | Receiver's ID. |
| `notes` | text ≤1000 | Required when not everything was delivered. |
| `refusedWeightKg` / `refusedVolumeM3` / `refusedPallets` | number | `PARTIAL` only, when the order has no `lines` (split order). |
| `refusedLines` | JSON text | `PARTIAL` with lines: `[{"orderLineId":"...","quantity":5,"notes":"caja rota"}]`. |
| `photos` | file, 0..5 | JPEG/PNG/WebP. |
| `signature` | file, 0..1 | The handwritten signature as an **image** (PNG recommended; the web portal draws it on a canvas and exports PNG). |
| `video` | file, 0..1 | **V88.** A short clip: MP4, WebM or QuickTime (`.mov`), at most `30 MB` by default (deployment setting `tms.storage.evidence.max-video-size`). The type is **sniffed from the bytes**; the part's declared type may be `video/*` or `application/octet-stream`. Anything else, a fake video or an oversized one is a `400` and nothing is recorded. Duration is not checked by the server - keep clips short (≤ 60 s recommended). |

The stop must have been reached (`arrive`) first (`409` otherwise). Files require
`evidenceEnabled: true` on the trip; with it `false`, send the result without files (`400` otherwise).
The answer is the portal trip; the order's `delivery` now has `result`, `receiverName`, `source:
"CARRIER_PORTAL"` and `evidenceCount`. A replay with the same key changes nothing.

**Video (V88):** the `video` part above. A rejected video rejects the whole request (the result is not
recorded either), so the app can fix it and resend with the **same** key. Record at 720p or lower; a
minute of 1080p does not fit in 30 MB.

**Payment at the door (V93, ADR-041):** when the order has cash-on-delivery terms (§3.3), the same request
may carry the payment, so "delivered and paid" is **one** offline entry:

| Part | Type | Rule |
|---|---|---|
| `collectionMethod` | text | `CASH`, `TRANSFER`, `YAPE_PLIN`, `CHECK`, `CREDIT` - one of the order's `acceptedMethods`. |
| `collectionAmount` | number | > 0, at most 2 decimals, and never more than `remaining`. |
| `collectionCurrency` | text | Optional; must equal the order's `currency` (no conversion). |
| `collectionReference` | text ≤100 | Operation number of a transfer / Yape-Plin, cheque number, receipt number. |
| `voucher` | file, 0..1 | Photo of the voucher or the payment screen (an image of the evidence allow-list). |

The payment is checked **after** the result is recorded and with the same rules as §3.3; a refused payment
(`400`/`409`) rolls the whole request back - result included - so the app corrects one entry and resends
it with the same key. Send the payment only with `DELIVERED` or `PARTIAL`.

### 3.2 Printable "Constancia de entrega"

The printable proof of delivery is an **office** page (`/trips/{tripId}/stops/{stopId}/pod` in the web
app, browser print-to-PDF) built from the same data: trip, stop, arrival/departure times, arrival
distance to the destination, each order's result, receiver, notes, photos and signature. The driver
app does not need an endpoint for it; to show the driver what was recorded, read
`GET /portal/trips/{tripId}` (the order's `delivery`) and the document evidence downloads:
`GET /portal/trips/{tripId}/documents/{documentId}/evidence/{evidenceId}/content`.

**For the customer (V93, ADR-041 §8):** the same receipt as a server-generated PDF is downloadable from the
customer's tracking link (`/t/{token}` → «Descargar constancia», API
`GET /api/v1/public/tracking/{token}/proof-of-delivery`), with photos, signature, receiver (first name and
initial), times and the amount paid. The driver app does not call it.

### 3.3 Cash on delivery («Cobro contra entrega», V93, ADR-041, new)

TMS **records** what was collected; it moves no money (D-01). The office reconciles it in «Cobranza en
ruta» and counts the cash the driver hands in.

**Read what to collect.** In `GET /portal/trips/{tripId}`, each `stops[].orders[]` carries
`cashOnDelivery` - `null` when the order has nothing to collect:

```json
"cashOnDelivery": {
  "currency": "PEN", "amount": 150.00,
  "acceptedMethods": ["CASH", "YAPE_PLIN", "CREDIT"],
  "paid": 100.00, "onCredit": 0, "remaining": 50.00,
  "collections": [
    {"id": "…", "kind": "COLLECTION", "method": "CASH", "amount": 100.00, "reference": "REC-001",
     "collectedAt": "2026-12-01T10:15:00-05:00", "hasVoucher": true, "source": "CARRIER_PORTAL"}
  ]
}
```

`paid` is money (every method but `CREDIT`), `onCredit` what was left on the customer's account,
`remaining` = `amount - paid - onCredit` (never below 0; it counts payments of the order on any trip).
`kind: ADJUSTMENT` rows are the office's corrections; show them, never create them.

**Record a payment on its own** (a split payment, or money that arrives after the goods):

`POST /portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections` - `multipart/form-data`,
permission `portal.delivery:report`, header `Idempotency-Key` (§1.3; action `COD_COLLECT`).

| Part | Type | Rule |
|---|---|---|
| `method` | text | Required. One of the order's `acceptedMethods`. |
| `amount` | number | Required. > 0, ≤ 2 decimals, ≤ `remaining`. |
| `currency` | text | Optional; the order's currency. |
| `reference` | text ≤100 | Optional. |
| `notes` | text ≤500 | Optional. |
| `collectedAt` | ISO-8601 | When the money changed hands (phone clock, offline-safe); defaults to now. |
| `voucher` | file, 0..1 | Optional photo of the voucher. |

Answer: the portal trip (`200`). Errors: `400` method not accepted / other currency / bad amount / voucher
not an image; `409` the order has nothing to collect, the order was not handed over at this stop
(`DELIVERED`/`PARTIAL`) yet, the amount exceeds `remaining`, or the trip is not on the road; `404` not
your trip. A replay with the same key answers the current trip and records nothing; the same key on
another action is `409`.

**Offline.** Queue it in the same ordered outbox as the delivery so it replays **after** it; keep the key
of the entry across retries. Show a queued payment as collected «pendiente de sincronizar».

**What the office sees** (§8): expected vs collected per trip, driver and day, differences, the vouchers,
and the cash hand-over («liquidación de caja»): one person records the count, another confirms it.

---

## 4. Load check before the first stop (V82, new)

A **check, not a dispatch**: it never moves the trip or an order (the warehouse dispatch is the
dispatch source, ADR-013). One check per trip. Discrepancies open a `LOAD_DISCREPANCY` incident for
the office (it appears in `incidents` of the trip and rings the office's bell).

### 4.1 Read the mode and the check

`GET /portal/trips/{tripId}/load-check` - `portal.trip:read`

```json
{
  "tripId": "6f0b...",
  "mode": "REQUIRED",
  "check": null,
  "photosEnabled": true
}
```

`mode`: `OFF` (do not offer it), `OPTIONAL` (offer it; default), `REQUIRED` (stop actions refused
until it exists). After the check:

```json
{
  "tripId": "6f0b...",
  "mode": "REQUIRED",
  "photosEnabled": true,
  "check": {
    "id": "c51e...",
    "outcome": "WITH_DISCREPANCIES",
    "notes": "Revisado en muelle 3",
    "hasPhoto": true,
    "checkedAt": "2026-12-01T07:42:10-05:00",
    "checkedByName": "Juan Pérez",
    "tripExceptionId": "e0a2...",
    "discrepancies": [
      { "orderId": "1d2c...", "orderNumber": "TO-000123", "orderLineId": "9a8b...",
        "materialCode": "SKU-100", "materialDescription": "Cemento 42.5 kg", "uom": "UN",
        "kind": "MISSING", "quantity": 5, "reason": "Faltan 5 bolsas" }
    ]
  }
}
```

### 4.2 Submit the check

`POST /portal/trips/{tripId}/load-check` - `multipart/form-data`, `portal.stop:execute`,
`Idempotency-Key` required. The trip must be `IN_TRANSIT`.

| Part | Type | Rule |
|---|---|---|
| `checkedAt` | ISO-8601 | When the driver confirmed. Optional (now). |
| `notes` | text ≤1000 | Optional. |
| `discrepancies` | JSON text | `[]` (or absent) = everything as planned. Else up to 200 items `{"orderId", "orderLineId"?, "kind", "quantity"?, "reason"}`: `orderId` must be on this trip, `orderLineId` (optional) a line of that order (from `stops[].orders[].lines[].orderLineId`), `kind` `MISSING`/`EXTRA`/`DAMAGED`, `quantity` > 0 optional, `reason` 1..300 chars required. |
| `photo` | file, 0..1 | Photo of the loaded truck. |

Build the checklist from `GET /portal/trips/{tripId}`: every `stops[].orders[]` with its quantities
and `lines`, and the `documents` of each stop. Answer: the same body as 4.1. Errors: `400` (invalid
discrepancy, mode `OFF`), `404` (not your trip), `409` (`conflict`: trip not on the road, or the trip
already has a check), `409 idempotency-key-reused`.

`GET /portal/trips/{tripId}/load-check/photo` downloads the photo (`Content-Disposition: attachment`).

---

## 5. Trip chat driver ⇄ office (V82, new)

Polling, no push/Realtime: poll `GET .../messages` every 15-30 s while the chat is open (and less
often for the unread badge). A message from the driver raises `TRIP_MESSAGE_RECEIVED` in the office
(once per unread burst).

### 5.1 Read the thread

`GET /portal/trips/{tripId}/messages` - `portal.trip:read`

```json
{
  "tripId": "6f0b...",
  "shipmentNumber": "SH-000123",
  "unreadCount": 1,
  "photosEnabled": true,
  "messages": [
    { "id": "m1...", "authorSide": "CARRIER", "authorName": "Juan Pérez", "body": "Tráfico en la Panamericana",
      "hasPhoto": false, "sentAt": "2026-12-01T09:01:00-05:00", "readAt": "2026-12-01T09:03:12-05:00", "mine": true },
    { "id": "m2...", "authorSide": "OFFICE", "authorName": "Despacho Lima", "body": "Ok, avisamos al cliente",
      "hasPhoto": false, "sentAt": "2026-12-01T09:04:00-05:00", "readAt": null, "mine": false }
  ]
}
```

Oldest first, the newest 500. `unreadCount` = office messages the carrier has not read. `readAt` on a
message = when the **other** side read it (use it for "seen" ticks on the driver's own messages).

### 5.2 Send a message

`POST /portal/trips/{tripId}/messages` - `multipart/form-data`, `portal.stop:execute`,
`Idempotency-Key` required.

| Part | Type | Rule |
|---|---|---|
| `body` | text | 1..1000 characters after trimming. |
| `sentAt` | ISO-8601 | When "Send" was pressed (kept through offline). Optional. |
| `photo` | file, 0..1 | Optional; requires `photosEnabled`. |

At least one of `body`/`photo`. Allowed on any trip the carrier can see (not only `IN_TRANSIT`).
Answer: the thread (5.1). Messages queued offline are shown by the app as "pending" until the
replay succeeds.

### 5.3 Mark the office's messages read / download a photo

* `POST /portal/trips/{tripId}/messages/read` - `portal.trip:read`, no body; answers the thread.
  Not idempotency-keyed (it is naturally idempotent); call it only online, when the chat is visible.
* `GET /portal/trips/{tripId}/messages/{messageId}/photo` - the photo bytes.

---

## 6. Correct a customer's location from the field (V82, new)

The phone's position at the stop is sent as a **proposal**; nothing changes until the office approves
it (masterdata permission). Use a fresh, high-accuracy fix (`maximumAge: 0`), and send the reported
accuracy.

### 6.1 Propose

`POST /portal/trips/{tripId}/stops/{stopId}/location-proposal` - JSON, `portal.stop:execute`,
`Idempotency-Key` required.

```json
{ "latitude": -12.046123, "longitude": -77.042877, "accuracyM": 8.4,
  "note": "La entrada es por la calle lateral", "capturedAt": "2026-12-01T10:12:30-05:00" }
```

`latitude` ∈ [-90, 90] and `longitude` ∈ [-180, 180] required (rounded to 6 decimals); `accuracyM` ≥ 0
optional; `note` ≤500 optional. Answer `200`:

```json
{
  "id": "p1...", "locationId": "l1...", "locationCode": "CLIENTE-1", "locationName": "Bodega San Martín",
  "locationAddress": "Av. Perú 123", "currentLatitude": -12.05, "currentLongitude": -77.04,
  "tripId": "6f0b...", "shipmentNumber": "SH-000123", "tripStopId": "s1...", "stopSequence": 1,
  "proposedByName": "Juan Pérez", "latitude": -12.046123, "longitude": -77.042877, "accuracyM": 8.4,
  "previousLatitude": -12.05, "previousLongitude": -77.04, "distanceFromCurrentM": 460,
  "note": "La entrada es por la calle lateral", "capturedAt": "2026-12-01T10:12:30-05:00",
  "status": "PENDING", "reviewedByName": null, "reviewedAt": null, "reviewNote": null,
  "createdAt": "2026-12-01T10:12:31-05:00"
}
```

Errors: `400` (coordinates missing/out of range, note too long), `404` (not your trip / stop not on
it), `409 idempotency-key-reused`.

### 6.2 Follow up

`GET /portal/trips/{tripId}/location-proposals` - `portal.trip:read`: the proposals of the trip with
their `status` (`PENDING`, `APPROVED`, `REJECTED`), reviewer and note. Show the latest per stop.

---

## 7. Positions: share the device's location while a trip is on the road (ADR-033)

The device reports where it is while its trip is on the road. TMS draws it on the office's live
fleet map, computes an ETA to the next stop from it, and **does nothing else with it**: a position
never marks a stop arrived, completed or failed (ADR-007). "Llegué" is still the driver's button.

### Endpoint

```
POST /api/v1/portal/trips/{tripId}/positions
```

| | |
|---|---|
| Auth | `Authorization: Bearer <Supabase access token>` of a **carrier user** (a membership with `carrier_id` holding `CARRIER_OPERATOR`). Same session as the portal; refresh the token as the Supabase SDK does. |
| Headers | `X-Company-Id: <company uuid>` (required, the company of the membership) · `Idempotency-Key: <uuid>` (required, 1-128 chars, **new per request**, kept with the request in the offline queue and resent unchanged on retry) · `Content-Type: application/json` |
| Permission | `portal.stop:execute` |
| Trip | One of the caller's carrier's dispatched trips (`GET /api/v1/portal/trips` lists them), with status `IN_TRANSIT`. |

### Request body

```json
{
  "source": "ANDROID_APP",
  "positions": [
    {
      "recordedAt": "2026-12-01T14:03:00-05:00",
      "latitude": -12.046374,
      "longitude": -77.042793,
      "accuracyM": 12,
      "speedKph": 34.5,
      "headingDegrees": 172.0,
      "batteryPercent": 81
    },
    {
      "recordedAt": "2026-12-01T14:04:05-05:00",
      "latitude": -12.050112,
      "longitude": -77.041980,
      "accuracyM": 9,
      "speedKph": 28.0,
      "headingDegrees": 175.5
    }
  ]
}
```

| Field | Type | Rules |
|---|---|---|
| `source` | string | `PORTAL_WEB` (default when absent) or `ANDROID_APP`; anything else is `400 invalid-request` (security review 2026-11-30: a free slug let a phone post as the company's own telematics feed). A label on the data, never an authority: trip and carrier always come from the session. Stored as the position's provider (`carrier-portal` or `carrier-app`). |
| `positions` | array | 1-200 items, **any order** (TMS sorts by `recordedAt`). |
| `recordedAt` | ISO-8601 with offset | When the device measured it (the GPS fix time), **not** when it is sent. Alias `occurredAt`. Not more than 5 min in the future (device clock skew) nor older than 24 h (`tms.tracking.max-age`). |
| `latitude` / `longitude` | number | WGS84, [-90, 90] / [-180, 180]. 6 decimals are kept. Aliases `lat` / `lon`, `lng`. |
| `accuracyM` | number, optional | Horizontal accuracy radius in metres. A fix worse than **500 m** is skipped. |
| `speedKph` | number, optional | 0-400 km/h, as measured by the device (Android `Location.getSpeed()` is m/s: multiply by 3.6). |
| `headingDegrees` | number, optional | [0, 360). |
| `batteryPercent` | number, optional | 0-100. Accepted, **not stored** in v1. Alias `battery`. |

### Response `200 OK`

```json
{ "recorded": 1, "skipped": 1, "refused": 0 }
```

- `recorded`: stored as new points.
- `skipped`: accepted and not stored - a point already stored (a replay), a point within the
  sampling interval of a stored one (one per `tms.tracking.min-interval`, 60 s by default, per trip
  and source), or an imprecise fix. **Not an error; do not retry.**
- `refused`: invalid for the intake (future clock, older than 24 h). **Do not retry**; the next fix
  replaces it.

A `200` means the whole request is settled: remove it from the queue.

### Idempotency, dedup and offline semantics

- **Dedup key** is `(trip, source, recordedAt)` (V29's unique index): sending the same point twice
  stores it once. A request replayed with the same `Idempotency-Key` after a lost response is
  therefore harmless - it comes back with those points as `skipped`.
- **Late batches are welcome.** After an offline period, send the backlog even if newer points were
  already sent: TMS backfills a point older than the newest one as long as no stored point of the
  same source lies within the sampling interval of it.
- Keep **at most 24 h** of backlog (older points are refused) and cap the local queue (the web portal
  keeps 240 points). Send oldest first, in batches of up to 200.
- Points are attributed to the trip in the URL; never reuse a queued request for another trip.

### Recommended sampling (client side)

| | Recommendation |
|---|---|
| Interval | One point per **60 s** at most (the server keeps one per minute anyway; denser costs battery and data for nothing). |
| Distance | Record when moved **>= 150 m** since the last recorded point, once the 60 s have passed. |
| Heartbeat | While stopped, one point every **5 min**, so the office does not see "sin señal" (stale after 10 min). |
| Accuracy | Request high accuracy (`PRIORITY_HIGH_ACCURACY` / fused provider); drop fixes with accuracy > 500 m on the device. |
| Batching | Online: send every 1-5 points (or every 1-2 min). Offline: queue, then flush in batches of <= 200 on reconnect. |
| When | **Only while the trip is `IN_TRANSIT`** and the driver has consented. Stop on trip completion, on a `409`, on logout. Never off duty. |
| Visibility | Show a persistent notification / indicator while sharing, with pause and stop (Android foreground service). |

### Errors (RFC 9457 `application/problem+json`, field `code`)

| HTTP | `code` | Meaning | Client action |
|---|---|---|---|
| 400 | `validation-failed` | Body invalid (empty or > 200 positions, missing `recordedAt`/coordinates, out-of-range values, bad `source`) or missing/oversized `Idempotency-Key`. | Fix the request; do not retry as is. Drop the offending batch. |
| 401 | `unauthenticated` / `invalid-token` | Token missing or expired. | Refresh the session, then retry the same request (same key). |
| 403 | `access-denied` / `company-scope-forbidden` | Not a carrier user, or the role lacks `portal.stop:execute`, or wrong `X-Company-Id`. | Stop sharing; tell the user. |
| 404 | `resource-not-found` | Trip does not exist or is not this carrier's (one answer for both). | Drop the queued points for that trip. |
| 409 | `conflict` | The trip is not on the road (`COMPLETED`, not dispatched yet...). | Stop sharing for that trip; drop its queued points. |
| 423 | `tenant-suspended` | The tenant is suspended (ADR-021). | Keep the queue; retry later with backoff. |
| 5xx / network | - | Transient. | Retry with exponential backoff (5 s, 10 s, 20 s... up to 5 min), same `Idempotency-Key`. |

### Does this truck need the phone? `locationFeed` (2026-12-01)

Every trip of `GET /api/v1/portal/trips` (and `trip` inside `GET /api/v1/portal/trips/{tripId}`) carries,
**only while the trip is `IN_TRANSIT`** (otherwise `null`):

```json
"locationFeed": { "gpsReporting": false, "lastPositionAt": "2026-12-01T11:02:10-05:00", "lastPositionSource": "DEVICE" }
```

| Field | Meaning |
|---|---|
| `gpsReporting` | `true` when the trip's latest position came from a **telematics feed** (the truck's own GPS, through a GPS provider connection) within the last 30 min. `false` means the office does not see the truck unless the driver shares. |
| `lastPositionAt` | The trip's latest position, whoever sent it; `null` when there is none. |
| `lastPositionSource` | `DEVICE` (this portal or the driver app) or `GPS` (a vendor feed); `null` when there is no position. |

It says whether a GPS is **reporting**, not whether one is installed: a carrier session never reads the
shipper's telematics accounts (V85 `p_carrier_scope`). The office's view carries the installed fact
(`vehicleHasGps`, below).

**What the app should do with it:** when `gpsReporting` is `false` on a trip on the road, prompt the
driver to share (the web portal shows «Este camión no está enviando GPS: comparte tu ubicación…»). A
prompt, never an automatic start: consent stays a gesture of the driver.

**Background sharing (native app):** the web portal can only share while it is open on screen (it keeps
the screen on with the Screen Wake Lock while sharing, and says so when the browser paused it in the
background). The Android app should share **in the background** through a foreground service with its
persistent notification, posting the same batches to `POST …/positions` with an `Idempotency-Key` per
batch and the sampling above. Nothing else changes in the contract.

### What the office sees

`GET /api/v1/monitoring/live-fleet` (office permission `monitoring.transport:read`) returns each trip
on the road with its last position, `source`, age, signal (`LIVE` < 10 min, `STALE`, `NONE`), next
stop with ETA and a state (`ON_TIME`, `AT_RISK`, `LATE`, `NO_SIGNAL`, `UNKNOWN`), and
`vehicleHasGps` (the truck has a device mapped on an enabled GPS provider connection, V85). The office
screen «Mapa en vivo» polls it every 25 s, labels each position «GPS del camión» or «Celular del
conductor», and for a truck without signal offers «Pedir ubicación al conductor»: a fixed message in the
trip chat (§5), which also reaches the phone as a push (ADR-039).

## 7b. Driver assistant: classify a problem the driver told (IA-6, ADR-035)

The driver tells what happened in their own words - typed, or dictated with the phone's speech
recognizer (Android `SpeechRecognizer`, `es-PE`) - and TMS suggests which option of the form to
pick, a cleaned-up description and an urgency. **It writes nothing.** The driver confirms or changes
the suggestion and submits through the ordinary action (`stops/{stopId}/fail`, `incidents`,
`stops/{stopId}/orders/{orderId}/delivery`), which keeps its `Idempotency-Key` and its offline queue.
The assistant is online-only: without signal, hide or disable it ("Sin señal") and let the driver
pick by hand. **Never queue a classify request and never block a report on it.**

### Endpoint

```
POST /api/v1/portal/trips/{tripId}/assist/classify-problem
```

| | |
|---|---|
| Auth | `Authorization: Bearer <Supabase access token>` of a carrier user (`CARRIER_OPERATOR`). |
| Headers | `X-Company-Id` (required) · `Content-Type: application/json`. **No `Idempotency-Key`**: nothing is written (only the AI usage ledger is metered). |
| Permission | `portal.stop:execute` - the permission of the actions the suggestion feeds. |
| Trip | One of the caller's carrier's dispatched trips; `stopId`, when sent, must be a stop of it. |
| Availability | Only when the shipper company has AI assistance turned on (`aiStatus` says otherwise). |

### Request body

```json
{ "context": "STOP_FAILURE", "text": "llegue a las diez y veinte y estaba cerrado, nadie contesta",
  "stopId": "91c2f6a4-0d7e-4c3b-9a55-0b6f3e1d2a10" }
```

| Field | Rules |
|---|---|
| `context` | Required. Which form, and therefore which catalogue: `INCIDENT` (a `TripExceptionType`; the four stop-only types `CUSTOMER_CLOSED`, `DELIVERY_REJECTED`, `ADDRESS_NOT_FOUND`, `DELIVERY_FAILED` only with a `stopId`; never `LOAD_DISCREPANCY`), `STOP_FAILURE` (`CUSTOMER_CLOSED`, `ADDRESS_NOT_FOUND`, `DELIVERY_REJECTED`, `DELIVERY_FAILED`, `OTHER`) or `DELIVERY` (a `DeliveryResult`: `DELIVERED`, `PARTIAL`, `REJECTED`, `FAILED`, `NOT_ATTEMPTED`). |
| `text` | Required, 1..2000 characters. What the driver said, as typed or transcribed. |
| `stopId` | Optional for `INCIDENT` (null = the whole trip); **required** for `STOP_FAILURE` and `DELIVERY`. |

### Response `200 OK`

```json
{
  "aiStatus": "GENERATED",
  "aiModel": "claude-opus-5-5",
  "context": "STOP_FAILURE",
  "category": "CUSTOMER_CLOSED",
  "description": "Llegué a las 10:20 y el local estaba cerrado; nadie contestó.",
  "urgency": "MEDIUM",
  "confidence": "HIGH",
  "allowed": ["CUSTOMER_CLOSED", "ADDRESS_NOT_FOUND", "DELIVERY_REJECTED", "DELIVERY_FAILED", "OTHER"],
  "generatedAt": "2026-12-01T10:21:04-05:00"
}
```

* `category` is always one of `allowed` - use it to preselect the form's option. `description`
  (≤ 500 characters, Spanish, first person) goes into the notes field; the driver may edit it.
  `urgency` is `LOW | MEDIUM | HIGH`; `confidence` is `LOW | MEDIUM | HIGH`.
* Any `aiStatus` other than `GENERATED` (`INSTALLATION_DISABLED`, `NOT_CONFIGURED`,
  `COMPANY_DISABLED`, `REFUSED`, `TRUNCATED`, `FAILED`) means **no suggestion**: `category`,
  `description`, `urgency` and `confidence` are `null`. Show "El asistente no está disponible ahora.
  Elija la opción a mano." and carry on.
* Label the suggestion as AI-generated ("Generado por IA · verifique antes de enviar").

### Errors (RFC 9457 `application/problem+json`, field `code`)

| HTTP | `code` | Meaning | Client action |
|---|---|---|---|
| 400 | `validation-failed` / `malformed-request` | Missing `context` or `text`, text > 2000, or no `stopId` for `STOP_FAILURE` / `DELIVERY`. | Fix the request; do not retry. |
| 401 | `unauthenticated` / `invalid-token` | Token missing or expired. | Refresh, retry once. |
| 403 | `access-denied` / `company-scope-forbidden` | Not a carrier user, or lacks `portal.stop:execute`. | Hide the assistant. |
| 404 | `resource-not-found` | Not your carrier's dispatched trip, or the stop is not on it. | Hide the assistant for that trip. |
| 423 | `tenant-suspended` | Tenant suspended (ADR-021). | Pick by hand. |
| 429 | `rate-limited` | The daily AI budget is spent (resets 00:00 UTC). | Pick by hand; do not retry today. |
| 5xx / network | - | Transient. | Pick by hand. Do **not** queue the request. |

### What is sent to the model

Only `text` and the list of allowed values with their Spanish meaning. Not the trip, the stop's
address, the customer, the plate or any person's name (ADR-035 addendum). Each call is metered in
`tms.ai_usage` with the caller's `carrier_id` (V83); a carrier can read only its own carrier's rows.

---

## 7c. An incident or a failed stop with a video (V88)

The two JSON endpoints of V70 also accept `multipart/form-data`, same path, same permission
(`portal.stop:execute`), same `Idempotency-Key` rules, with one optional `video` part (rules of 3.1):

* `POST /portal/trips/{tripId}/incidents` - parts `exceptionType` (required), `tripStopId`,
  `occurredAt`, `notes` (≤1000), `video`.
* `POST /portal/trips/{tripId}/stops/{stopId}/fail` - parts `exceptionType` (required), `occurredAt`,
  `notes` (≤500), `video`.

The video is attached to the incident the request opens (or to the open one it restates) in the same
transaction. The answer is the portal trip; each `incidents[]` item now carries `videoCount`. Send JSON
as before when there is no video.

---

## 8. What the office does with it (for context; not callable by a carrier)

| Office endpoint | Permission |
|---|---|
| `GET/POST /planning/trips/{tripId}/messages`, `POST .../messages/read`, `GET .../messages/{id}/photo` | `planning.trip:read` / `planning.trip:execute` |
| `GET /planning/trip-messages/unread` | `planning.trip:read` |
| `GET /planning/trips/{tripId}/load-check`, `GET .../load-check/photo` | `planning.trip:read` |
| `GET /masterdata/location-proposals?status=PENDING`, `POST .../{id}/approve|reject` `{"note"}` | `masterdata.location:read` / `:manage` |
| `GET/PUT /admin/companies/current/driver-app` `{"loadCheckMode": "OFF|OPTIONAL|REQUIRED"}` | `iam.company:read` / `:manage` |
| `GET /planning/trips/{tripId}/exceptions/{exceptionId}/evidence`, `GET .../evidence/{id}/content` (V88, incident videos) | `planning.trip:read` |
| `GET /cash-on-delivery`, `/export`, `/trips/{tripId}`, `.../collections/{id}/voucher` (V93, «Cobranza en ruta») | `settlement.invoice:read` |
| `POST /cash-on-delivery/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections`, `.../orders/{orderId}/adjustments`, `.../trips/{tripId}/handovers` | `settlement.payment:record` |
| `POST /cash-on-delivery/handovers/{id}/confirm|reject` (four eyes: never whoever recorded the count) | `settlement.payment:confirm` |
| `GET/PUT/DELETE /orders/{orderId}/cash-on-delivery` (the order's terms) | `orders.order:read` / `:manage` |

A carrier user calling these gets `403`.

---

## 9. Isolation guarantees

* The carrier comes from the membership; a carrier only ever reaches trips assigned to it **and**
  already dispatched by the warehouse. Everything else is one `404`.
* In the database, every table behind these endpoints (`trip_message`, `trip_load_check`,
  `trip_load_check_line`, `location_position_proposal`, and V70's execution tables) has a RESTRICTIVE
  row-level policy keyed on `tms.current_carrier_id()`: even a missing predicate in code could not
  return another carrier's rows (proved by `DriverAppParityIntegrationTest`).
* V93: `order_cash_on_delivery` (read only, the orders of your trips), `cod_collection` (read and insert
  `COLLECTION` rows of your trips; never update, delete or correct) and `cod_handover` (read only) carry the
  same RESTRICTIVE policy (proved by `CashOnDeliveryIntegrationTest`).
* Tenant isolation (company) applies on top (ADR-005).

## 10. Change policy

Additive changes (new optional fields in responses, new endpoints) may happen without notice; ignore
unknown JSON fields. Anything breaking gets a `v2` document.

---

## 11. Push notifications (V88, ADR-039, new)

TMS rings the driver's phone through **Firebase Cloud Messaging (HTTP v1)**. The app registers its FCM
registration token with TMS; TMS never talks to the app any other way. A push is a **nudge, not data**:
on receiving one, re-read the trip (`GET /portal/trips/{tripId}`) or the chat. Delivery is best effort
and at least once.

### 11.1 Register (or refresh) this phone

`POST /portal/devices` - JSON, permission `portal.trip:read` (every carrier user), header `X-Company-Id`.
No `Idempotency-Key` needed: the call is **idempotent on the token**.

```json
{ "platform": "ANDROID", "registrationToken": "<FCM registration token>", "appVersion": "1.4.0" }
```

| Field | Rule |
|---|---|
| `platform` | `ANDROID` (the app). `WEB` is accepted but never targeted (Web Push is out of scope). |
| `registrationToken` | Required, ≤4096 characters. **Sensitive**: never echoed, never logged by TMS. |
| `appVersion` | Optional, ≤40 characters. |

`200 OK`:

```json
{ "id": "3f0c…", "platform": "ANDROID", "appVersion": "1.4.0",
  "lastSeenAt": "2026-11-30T13:05:00Z", "createdAt": "2026-11-30T08:00:00Z" }
```

Call it **after every sign-in, on every app start, and in `FirebaseMessagingService.onNewToken`**. The
same token by the same user returns the same `id` (refreshes `lastSeenAt`/`appVersion`). Keep the `id`
for logout. The same token registered by another user of the company (a shared phone) moves the
registration to the new user. Errors: `400` (bad platform / empty token), `403` (not a carrier user),
`409` (the token is still registered for **another carrier** of the company - log out there first),
`423` (tenant suspended - retry on the next start).

### 11.2 Logout

`DELETE /portal/devices/{id}` - `204 No Content`, also when already logged out. `404` when the id is not
one of the caller's own devices. Call it **before** clearing the session on sign-out, so the phone stops
ringing for this user.

A token FCM reports as `UNREGISTERED` (app uninstalled, data cleared) is revoked by TMS automatically;
the next `onNewToken` + register brings the phone back.

### 11.3 What arrives

An FCM message with a `notification` (title/body in Spanish, ready to show) and `data`:

| `data.type` | When | Other `data` keys | Suggested action on tap |
|---|---|---|---|
| `TRIP_DISPATCHED` | The warehouse dispatched a trip of your carrier; it is now in the portal. Once per trip. | `tripId`, `pushId` | Open the trip |
| `CHAT_MESSAGE` | The office wrote in the trip chat. Body = the message (cut at 140 chars) or «Te enviaron una foto.» | `tripId`, `pushId` | Open the chat (section 5) |
| `STOPS_RESEQUENCED` | The office changed the order of the stops of a trip you already see. | `tripId`, `stopId` (the next outstanding stop, when known), `pushId` | Re-read the trip, show the next stop |

Android specifics: `android.priority = HIGH`, `android.notification.channel_id = "tms_driver"` (create
that channel at startup, importance HIGH), `collapse_key = <type>-<tripId>` (a newer push of the same
kind for the same trip replaces the older one). All `data` values are strings. Treat unknown `type`
values as "open the trip list" - new types may be added.

### 11.4 Who receives

Every phone registered by an active user of the trip's carrier in that company. There is no per-driver
targeting yet (TMS has no link from a fleet driver to an app user): a carrier with several drivers
receives pushes for all its trips. A trip rings only once the portal can show it (dispatched by the
warehouse), so a tap never lands on "trip not found".
