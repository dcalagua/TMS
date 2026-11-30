# Carrier app API v1

The HTTP contract a carrier-side client (the web portal PWA, the native Android driver app) uses
against TMS. Other sections of this document may be added by other branches; this one is owned by
ADR-033.

## Positions: share the device's location while a trip is on the road (ADR-033)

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
| `source` | string | `PORTAL_WEB` (default when absent), `ANDROID_APP`, or a provider slug `^[a-z0-9][a-z0-9._-]{1,63}$`. A label on the data, never an authority: trip and carrier always come from the session. Stored as the position's provider (`carrier-portal`, `carrier-app`, or the slug). |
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

### What the office sees

`GET /api/v1/monitoring/live-fleet` (office permission `monitoring.transport:read`) returns each trip
on the road with its last position, `source`, age, signal (`LIVE` < 10 min, `STALE`, `NONE`), next
stop with ETA and a state (`ON_TIME`, `AT_RISK`, `LATE`, `NO_SIGNAL`, `UNKNOWN`). The office screen
«Mapa en vivo» polls it every 25 s.
