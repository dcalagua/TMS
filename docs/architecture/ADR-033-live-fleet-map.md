# ADR-033 - Live fleet map: polled positions, the carrier's device as a GPS source, informative states

- **Status:** Accepted and implemented (V81, 2026-11-30)
- **Date:** 2026-11-30
- **Relates to:** ADR-007 (tracking ports; *a position informs a person and never moves a lifecycle*),
  ADR-010 (routing port), ADR-011 (stop ETA, StopScheduleEngine), ADR-018 / V70 (carrier portal, carrier
  RLS), ADR-019 (offline outbox; `/shipment-tracking` is not a live map), ADR-029 (customer tracking link).
- **Migration:** `V81__live_fleet_map.sql`
- **Contract for device clients:** `docs/integrations/CARRIER_APP_API_V1.md` (positions section)

## Context

CLAUDE.md listed *live fleet map tracking* under "Deferred by decision", to be lifted by a concrete
requirement and an ADR. The requirement is now concrete: a prospect migrating from Drivin (driv.in)
runs its day from a control tower that shows every vehicle on a map with its status, and will not
switch to a TMS that cannot. A native Android driver app is being built in parallel and will be the
main GPS source in production; until then, and for carriers that will not install anything, the
carrier portal PWA (ADR-018/019) is already on the driver's phone.

What already existed: the normalised position contract and storage (V29, `tms.tracking_position`,
`TrackingIntakePort` with sampling and validation), the per-trip track on the trip screen, the
ADR-011 schedule engine, and the portal sending the phone position only on «Llegué» (V75).

## Decision

### 1. Live fleet map lifted from "Deferred", and only that

`GET /api/v1/monitoring/live-fleet` (permission `monitoring.transport:read`, company-scoped) returns
every trip **on the road** (`IN_TRANSIT`) with: last position (lat, lon, recorded at, source, speed,
heading, age), signal (`LIVE` / `STALE` / `NONE`), carrier, plate and driver display name (the
warehouse dispatch's, else the plan's), next stop with its ETA, progress (stops resolved / total),
open incidents and a marker state. `GET .../live-fleet/{tripId}` adds the stops (planned route,
done/pending), the recent track and the orders of the next stop (for «Compartir seguimiento»,
ADR-029). The office screen «Mapa en vivo» (`/live-map`) and a mini-map card in the control tower read it.

What stays deferred: **Supabase Realtime** (the screen polls, every `refreshSeconds` = 25 s by
default), **route optimisation**, **automatic arrival detection** and any lifecycle driven by a
position.

### 2. ADR-007's rule is unchanged

A position informs a person and never moves a lifecycle. Concretely: no stop is arrived, completed
or failed by a position; no exception, notification or timeline entry is written for one; the marker
states below are computed on read and stored nowhere. The integration test asserts that after a
position report the stop is still `PENDING` and there is no `ARRIVED_AT_STOP` event. «Llegué» is a
button a person presses.

### 3. Device positions: one client-agnostic batch intake

`POST /api/v1/portal/trips/{tripId}/positions` (carrier session, permission `portal.stop:execute`,
`Idempotency-Key` required) accepts 1-200 positions `{recordedAt, latitude, longitude, accuracyM?,
speedKph?, headingDegrees?, batteryPercent?}` and a `source`: `PORTAL_WEB` (default, provider slug
`carrier-portal`), `ANDROID_APP` (`carrier-app`) or a provider slug. It writes **through the existing
intake** (`TrackingIntakePort` -> `TrackingIngestionService`, same validation, same table), never
around it. Boundaries are the portal's (ADR-018/V70): carrier users only, the trip must be one of the
caller's carrier's dispatched trips (404 otherwise), and it must be `IN_TRANSIT` (409 otherwise).

- **Dedup / idempotency.** The business identity is V29's unique `(company, trip, provider,
  occurred_at)`: a replayed point is a `DUPLICATE`, stored once. The `Idempotency-Key` is kept as the
  point's `correlation_reference` (with `#index` in a batch). No receipt table is needed.
- **Out-of-order tolerance.** A new port method `recordTolerant` backfills a point older than the
  newest stored one (V29's `record` calls that `STALE` and drops it, which is right for a vendor feed
  and wrong for a phone that sends its tunnel backlog after a live point). The sampling floor still
  holds: a late point is stored unless a point of the same feed lies within `tms.tracking.min-interval`
  of it (`THINNED`). Partner feeds through the integration API keep the strict rule.
- **Imprecise fixes** (accuracy > 500 m) are skipped. Battery is accepted and not stored in V1.

The web portal uses `navigator.geolocation.watchPosition` while a trip is on the road and the app is
open; it records at most one point per minute, and only when the phone moved >= 150 m or 5 minutes
passed; points queue in the existing IndexedDB outbox (ADR-019) as a `POSITION` entry with their own
`Idempotency-Key` and replay on reconnect, hidden from the sync sheet and the pending counter, and
dropped (not marked failed) when the server refuses them. At most 240 queued positions are kept.

### 4. Marker states, informative

`LiveFleetAssessment` (pure): `signal` = `NONE` without a position, `STALE` older than
`tms.live-fleet.stale-after` (10 min), else `LIVE`. `scheduleState` against the next stop's window
end: `LATE` if the ETA (or the arrival) is after it, or the window has closed with nobody there;
`AT_RISK` if the ETA lands within `risk-margin` (15 min) of it or the trip has an open incident;
`ON_TIME`; `UNKNOWN` with no estimate. Marker precedence: `LATE`, then `NO_SIGNAL`, then the schedule.

The ETA is, in order: the arrival itself when the vehicle is at the stop (`AT_STOP`); from the last
position through `StopScheduleEngine` with one leg from **`RoutingPort.quickEstimate`** (`LIVE_POSITION`);
the stamped ADR-011 plan (`PLAN`); else none. `quickEstimate` is a new default method on the routing
port: the local geodesic estimate, **never cached and never sent to a vendor** - caching a moving
point would add a row to `tms.travel_estimate` per vehicle per poll. Its provenance is `FALLBACK`,
so the ETA is visibly an estimate (ADR-010).

### 5. Privacy

Positions exist only while a trip is `IN_TRANSIT`: the intake refuses any other trip
(`NOT_TRACKABLE`), the portal endpoint answers 409, and the portal stops sharing when the trip leaves
the road. Sharing from the portal is opt-in per user and visible: «Activar» the first time, a
permanent «Compartiendo ubicación» chip with «Pausar» and «Dejar de compartir». No driver identity
is stored on a position (V29). Retention follows the existing tracking policy unchanged
(`docs/domain/TRACKING_V1.md` section 5: `tms.tracking.max-age` bounds intake, purging is an
operational task over V29's `ix_tracking_position_occurred_at`; no scheduled purge is added here). A carrier session reads and writes only its own
carrier's positions (V81 RLS, below).

### 6. Demo simulator, fenced

`DemoPositionSimulator` writes interpolated positions (provider `demo-simulator`, visibly labelled
«Simulación (demo)») for every trip on the road, along origin -> stops, waiting just short of the
next unresolved stop until somebody marks it arrived. It exists only under the Spring profile
`demo` **and** with `tms.demo.position-simulator.enabled=true`; if the `prod` profile is also active
it refuses to run unless `allow-on-production-profile=true`. A production deployment has none of
the three.

### 7. Schema (V81)

- `p_carrier_scope` RESTRICTIVE policy on `tms.tracking_position` (V57/V70 shape): a carrier
  transaction sees and writes positions of its own carrier's trips only.
- `ix_trip_company_on_road ON tms.trip (company_id) WHERE status = 'IN_TRANSIT'`: the map's base
  question, sized by the fleet out today rather than the history. The latest position per trip is
  read with one `LATERAL ... LIMIT 1` probe of V29's `ix_tracking_position_trip_recent`; no new index.

No new permission (sharing a position is part of executing my trip; reading the map is monitoring),
no new table, no provider value list.

## Consequences

- One poll = one statement for the trips, one for their latest positions, then one batched lookup
  per foreign name (carrier, vehicle, driver, destination). Nothing per vehicle hits the database.
- Losing positions still costs a map and no business fact.
- The Android app needs no further backend work for positions: it posts the same document with
  `source: ANDROID_APP`.
- Not done: marker clustering (no clustering library in the project; at 100-300 vehicles the map is
  legible and a cluster would hide the red truck), background location in the PWA (browsers stop
  `watchPosition` when the app is backgrounded - this is what the native app is for), storing battery.
