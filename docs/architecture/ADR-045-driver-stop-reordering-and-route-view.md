# ADR-045 - The driver reorders their pending stops, and sees the route on a map

**Status:** Accepted
**Date:** 2026-12-02
**Migration:** V97 (`V97__driver_stop_reordering.sql`)
**Amends:** ADR-034 ("it proposes and a person applies; nothing resequences a trip by itself, and never after
dispatch"), ADR-037 (re-optimising a trip on the road is the office's)
**Constrained by:** ADR-005 (tenant RLS), ADR-007 / ADR-033 (a position informs and never moves a lifecycle),
ADR-010 (routing port, OSRM addendum), ADR-011 (stop ETA), ADR-013 §9 (the plan and the loading order before
dispatch), ADR-018 / V70 / V82 (carrier portal, idempotency receipts, trip chat), ADR-032 (customer
notices), ADR-044 (driver identity, `tms.current_driver_id()`)
**Decision record:** `docs/roadmap/2026-12-PLAN_PLANIFICACION_COBRANZA_TRANSPORTISTA.md` §6b, D3 (approved by
the owner on 2026-12-02)
**Contract:** `docs/integrations/CARRIER_APP_API_V1.md` §2c

## Context

Drivers know things the plan does not: the market that opens at ten, the street closed this morning, the
customer who phoned to say "come after lunch". Until now the order of a trip's stops could be changed only
by the office - before dispatch by the route editor or the optimiser (ADR-034), on the road by the en-route
re-optimisation (ADR-037). A driver who wanted another order had to call, or just drive it differently, and
the TMS kept promising customers the office's ETAs. The prospect migrating from Drivin expects the driver
app to let the driver reorder, and to show the route on a map.

ADR-034 states "nothing resequences a trip by itself". That rule was about jobs, listeners and positions -
no machine reorders a trip - and it stays. The driver is a person.

## Decision

### 1. The company decides how much the driver decides

`company_settings.driver_stop_reorder` (V97): `FREE` (default, the owner's decision), `APPROVAL` or
`DISABLED`, edited in «Configuración › App del conductor» next to the load check and «Iniciar viaje»
(`DriverAppSettingsPort.driverStopReorder`, `PUT /admin/companies/current/driver-app`, optional field).

### 2. What the driver may move, and when

* **Only while the trip is `IN_TRANSIT`.** Before dispatch the plan - and the warehouse's loading order,
  which follows the stop order (ADR-013 §9) - belongs to the office: `409 stop-reorder-not-on-road`.
* **Only `PENDING` stops.** Resolved stops and the one the vehicle is at keep their place in front (ADR-037's
  rule). The driver sends a permutation of the pending stops (`stopIds`); a repeated or foreign id is `400`;
  a list that is not today's pending set, or a stale `tripVersion`, is `409 stop-sequence-changed` - the
  same two conflicts as ADR-037's `/apply`, with a code of their own so the app reloads instead of retrying.
* **`DISABLED`:** `409 stop-reorder-disabled`.
* **Online only.** The preview and the version are the server's; the reorder is not part of the offline
  outbox (ADR-019). The map may be shown from a cached read.

### 3. One write path: the office's

`EnRouteOptimizationService.apply` was split: its write half is now `resequenceOnRoad` - the frame from
`RouteFrameLoader`, the plans before and after (`RouteFrame.evaluate`), `Trip.resequence` (V78 columns),
the ETAs re-stamped from the vehicle's start, `saveAndFlush` under the trip's row lock and version, the
`TRIP/UPDATE` audit with `change=STOP_SEQUENCE`, `phase=EN_ROUTE`, and the ETA-moved customer notice of
ADR-032 (`CustomerNoticeTrigger.etaRecomputed`). The office's en-route apply and the driver's reorder both
call it; no formula is duplicated. The preview (`POST .../stop-sequence/preview`) is the same frame and
`evaluate`, writing nothing.

* **`FREE`:** applied at once with `sequence_source = DRIVER` (V97 extends `ck_trip_sequence_source`), audit
  extras `by=DRIVER`, `reorderMode=FREE`. The office is told in the trip chat by a message **written as the
  driver** on the `CARRIER` side (`TripMessageService.carrierNotice`) - the truth, as in ADR-037 §2, and the
  office's unread badge and bell ring as for anything the driver says. The trip workspace shows «Orden
  cambiado por el conductor».
* **`APPROVAL`:** `tms.stop_sequence_proposal` (V97) keeps the proposal - the pending stop ids in order, the
  trip version, the preview's km and window figures, who proposed - one `PENDING` per trip (a partial unique
  index; a newer proposal supersedes the open one in the same transaction). The office lists them
  (`GET /planning/trips/{id}/stop-sequence-proposals`, `planning.trip:read`), approves
  (`POST .../{proposalId}/approve`, `planning.trip:manage`: re-validated against the trip as it is now -
  pending, on the road, the pending set unchanged, the optional version current - then applied through
  `resequenceOnRoad`, source `DRIVER`, the approver as the trip's `updated_by` and the proposal's
  `decided_by`) or rejects with a reason (`POST .../reject`). The answer reaches the driver as an office
  chat message and in `reorder.proposal` of the route. A proposal made stale by the road is refused (409),
  not silently applied, and stays pending until the office rejects it.
* **Idempotency:** `PUT .../stop-sequence` requires `Idempotency-Key`; `tms.portal_action_receipt` gains the
  action `STOP_REORDER`; a replay answers `outcome: REPLAYED` and records nothing.
* **Not told: the warehouse** - ADR-037 §2's reasoning is unchanged.
* The portal's «La oficina reordenó tus paradas» banner (ADR-037) is not shown for `source = DRIVER`.

### 4. The route on a map

`GET /portal/trips/{tripId}/route` (`portal.trip:read`), through `PortalTripService.visibleTrip` like every
portal read - a driver login reaches only its own trips (ADR-044), one `404` for everything else. It answers
origin, stops (status, coordinates, window, contact, the stamped `plannedArrivalAt` and an `eta` - live from
the vehicle for pending stops on the road, else the stamped one, each with its provenance; no new ETA
arithmetic), the last position, the legs (from `RoutingPort` through the same frame, `ROAD`/`ESTIMATE`), the
vehicle start, `sequenceSource`, `reorder {mode, allowed, blockers[], requiresApproval, proposal}` and
`geometry`.

The database is read in one read-only transaction; the road line is asked for **after** it, so a slow road
provider never holds a connection.

### 5. Why OSRM is optional

* **Kilometres and ETAs come from `RoutingPort`** (ADR-010), with their provenance, exactly as today. A
  deployment with no road provider reorders and compares on the geodesic estimate, marked `ESTIMATE`.
* **The street line is a nice-to-have.** `RouteGeometryPort` (`shared.reference`) asks the configured road
  adapter for it: `RoutingProviderAdapter.geometry` (default empty; the local estimator draws nothing),
  implemented by `OsrmRoutingProvider` with `/route/v1/{profile}/...?overview=simplified&geometries=polyline6`
  (at most 100 waypoints), under `RemoteRoutingProviderSupport`'s never-throw contract and **the same circuit
  breaker** as the distances. `RouteGeometryService` keeps a small in-memory cache (256 lines, 6 h, keyed by
  company, provider and the exact points; empty answers are not cached). No coordinate goes to any third
  party beyond the provider the deployment configured. Without it `geometry` is `null` and the clients draw
  straight dashed lines labelled «líneas rectas, no siguen las calles».
* **Turn-by-turn navigation is delegated** to Google Maps and Waze by deep link
  (`https://www.google.com/maps/dir/?api=1&destination=lat,lon`, `https://waze.com/ul?ll=lat,lon&navigate=yes`),
  plus «WhatsApp» (`https://wa.me/<digits>`) and «Llamar» to the stop's contact. TMS builds no navigation.
* **Android** may display the map with the Google Maps SDK for Android (pricing to be confirmed in the
  quotation); the web portal uses Leaflet with the configurable tiles (`shared/maps/leafletMap.ts`).

### 6. Tenancy and row-level security

`tms.stop_sequence_proposal` has the tenant policy (ADR-005) and a RESTRICTIVE `p_carrier_scope` that defers
to `tms.trip` through `EXISTS` - whose own policy, since V96, narrows a driver session to that driver's
trips. `tms_app` holds `SELECT, INSERT` and `UPDATE` only on the decision columns; no `DELETE`. Proved by
`DriverStopReorderIntegrationTest` (another driver's session sees and updates nothing; another tenant sees
nothing).

### 7. Observability

`tms.planning.driver_stop_reorder{outcome}` (`applied`, `proposed`, `approved`, `rejected`, `conflict`,
`refused_disabled`) and `tms.routing.geometry.lookups{outcome}` (`provider`, `cache`, `none`).

## Amendments, precisely

* **ADR-034** - "nothing resequences a trip by itself, and never after dispatch" now reads: no job, listener
  or position resequences a trip; a **person** does - the office before dispatch (ADR-034) and on the road
  (ADR-037), and the trip's **driver** on the road, for the pending stops only, as the company allows
  (`FREE`/`APPROVAL`). `sequence_source` gains `DRIVER`.
* **ADR-037** - "re-optimising a trip on the road is the office's" now reads: the office's or the driver's.
  Its write path is shared; its conflict rules apply unchanged to the driver; ADR-037 §2's chat notice is
  mirrored (the driver writes to the office).

## Consequences

* A driver's local knowledge reaches the ETAs and the customer notices instead of silently contradicting
  them; the office sees every change in the chat and on the trip.
* `APPROVAL` costs the office a click per change; `FREE` trusts the driver and keeps the audit trail
  (`TRIP/UPDATE`, `by=DRIVER`, km before and after).
* **Known edges, accepted.** A pending proposal stays pending when the trip completes (it is history, and
  `applicable=false` says it can no longer be applied). The live ETA of the route read uses the same 30-minute
  position rule as ADR-037. The office trip list does not yet filter by `sequence_source`; the trip workspace
  card and the chat are where the office sees it.
* **Not done.** Automatic re-optimisation (still no job), reordering before dispatch by the driver, moving
  stops between trips, turn-by-turn navigation inside TMS, a traffic model.
