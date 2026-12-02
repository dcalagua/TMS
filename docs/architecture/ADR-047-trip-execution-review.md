# ADR-047 - Trip execution review («Retroalimentación de viajes»), phase 1

**Status:** Accepted (product owner, 2026-12-02: "procede con toda la fase 1"). Implemented with **V99**.
**Date:** 2026-12-02
**Constrained by:** ADR-005 (tenant RLS), ADR-007 (a position informs and never moves a lifecycle), ADR-011
(geofence = a circle on a location), ADR-018/ADR-044 (carrier boundary), ADR-033 (live map, polled).
**Numbering:** V99 because V95-V98 belong to sibling branches of the same release (ADR-043, ADR-044, ADR-045,
ADR-046).

## Context

A customer asked for feedback from the platform about how dispatches and deliveries really went: did the
carrier stop where it should not, was it stuck in traffic, did it take too long at a customer, is a
customer's location right. TMS already keeps every fact needed - the GPS track of each trip on the road
(V29/V81, phone or truck telematics), the stop times (V27), the phone's position at «Llegué» (V75), the
planned departure (V25) and service time (V43), the locations' coordinates and geofences (ADR-011) - but
nothing reads them back. Phase 1 does, **without a road provider** (OSRM is phase 2).

## Decision

### 1. Seven findings, informative only

`ExecutionReviewAnalyzer` (pure, `planning.application.review`) reads one trip and produces:

| Type | Rule (defaults, `tms.execution-review.*`) | Severity |
|---|---|---|
| `LONG_STOP` | Stayed within 100 m for >= 15 min outside the origin's and every stop's geofence (location's own radius, else 150 m). On the road, a stop still in progress is `ongoing`. | WARNING |
| `SLOW_MOVEMENT` | Moved slower than 10 km/h for >= 15 min away from the places, not counting stops of >= 5 min: congestion, probably. | INFO |
| `CUSTOMER_WAIT` | «Llegué» to stop completion longer than the place's service time + 10 min. | WARNING |
| `DEPOT_DELAY` | Departure more than 15 min after the planned departure. | WARNING |
| `OUT_OF_SEQUENCE` | A stop reached before a stop planned ahead of it. | INFO |
| `ARRIVAL_NOT_MARKED` | The GPS was inside a stop's geofence for >= 3 min and nobody pressed «Llegué». | INFO |
| `LOCATION_MISMATCH` | «Llegué» pressed more than 200 m from the stored location. | WARNING |

A finding **never moves a trip, a stop or an order** (ADR-007): no state, no notification, no timeline
entry. It informs a person. Automatic arrival detection stays deferred; `ARRIVAL_NOT_MARKED` only says the
GPS saw it.

**GPS quality.** The GPS-based findings are only as good as the track, so each review says how much of the
trip the positions cover: `COMPLETE` (>= 70 % with no gap over 10 min counted), `PARTIAL`, `NONE`. The
web portal shares position only while it is open (ADR-033), so reliable findings need the Android app in
the background or truck telematics; the screens say so.

### 2. Storage (V99) and when a review is made

- `tms.trip_execution_review` (one row per trip: GPS quality, coverage, largest gap, planned/driven km,
  finding count, analysis version, analysed at) and `tms.trip_execution_finding`. Derived data: a review is
  **replaced as a whole** when recomputed, so the runtime role may delete.
- `ExecutionReviewJob` (on by default, every 5 min) reviews trips completed in the last 7 days that have no
  current review - the cross-tenant "which companies" question on the owner connection, each company's work
  under `SystemJobAuthentication`. `POST .../recompute` («Recalcular») stores one on request.
- `GET` never writes: a trip on the road, or a completed trip not yet reviewed, gets a **provisional**
  review computed for that answer.
- Tenancy: `p_tenant_company_scope`; RESTRICTIVE `p_carrier_scope` = `current_carrier_id() IS NULL` -
  the office's analysis of a carrier's work is not the carrier's to read (V71/V72's rule).

### 3. API (office; no new permission)

| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/planning/trips/{tripId}/execution-review` | `monitoring.transport:read` |
| POST | `/api/v1/planning/trips/{tripId}/execution-review/recompute` | `planning.trip:execute` |
| GET | `/api/v1/planning/execution-review/findings?dateFrom&dateTo&type&carrierId&driverId&locationId&page&size` | `monitoring.transport:read` |
| GET | `/api/v1/planning/execution-review/findings/export` (CSV `;`, UTF-8 BOM, <= 20 000 rows) | `monitoring.transport:read` |
| GET | `/api/v1/planning/execution-review/summary?dateFrom&dateTo&groupBy=CARRIER\|DRIVER` | `monitoring.transport:read` |
| GET | `/api/v1/planning/execution-review/locations?dateFrom&dateTo&onlyIssues` | `monitoring.transport:read` |

Periods are company-zone days, at most 92, filtered by the trip's departure (locations: by the stop's
arrival). The summary's `minutesLost` adds unplanned stops, slow movement, late departures and the part of
each customer wait beyond the planned service time. The location report gives, per destination, visits,
measured visits, the median distance between «Llegué» and the stored point, and - with at least two measured
visits and a median beyond 200 m - a **suggested** point (the median of where «Llegué» was pressed) and the
real average service time against the planned one. A suggestion is read by a person, who corrects the
location in the master; nothing is written automatically (the driver's proposals of V82 stay the way the
field changes a location).

**Live map.** Each vehicle of `GET /monitoring/live-fleet` carries `stoppedSince` / `stoppedMinutes` when it
has stayed within the stationary radius for >= 15 min, has a signal, and is not at the stop it is serving
or about to serve - one batched statement (`LatestPositionPort.stationarySinceByTrip`), nothing per vehicle.

### 4. Frontend

The trip workspace shows a «Retroalimentación» card for trips on the road or completed (GPS quality,
findings timeline, a map with the planned stops, the GPS track and the findings, «Recalcular»).
`/reporting/execution-feedback` «Retroalimentación de viajes»: «Hallazgos» (filters, CSV), «Por
transportista / conductor», «Ubicaciones» (with the suggested point and a link to the location). The live
map shows «Detenido N min».

## Consequences

- No new permission, no new provider, no lifecycle change. One background job, cheap and bounded.
- Thresholds are deployment configuration; per-company thresholds are a later, additive change.
- Without OSRM the planned route is drawn as straight lines between stops and there is no route-deviation
  finding. **Phase 2** (with OSRM): the planned route on real roads, a corridor deviation finding and extra
  road km, and the GPS track snapped to roads. **Phase 3:** historical speeds by zone and hour learned from
  the companies' own tracks, feeding the ETAs and the delay-risk model (ADR-036).

## Alternatives rejected

- **Writing findings into `trip_exception` or the timeline.** Those are facts a person reported; a derived
  reading must not look like one, and must be replaceable when the rules change.
- **Automatic location correction.** A median of a few presses is evidence, not a fact; a person decides.
- **Commercial traffic data in phase 1.** Paid per request and not needed to tell a long stop from a
  delivery; it may come later for ETAs only.
