# Carrier App API v1 (driver app)

**Audience:** the developer of the native Android driver app. **Status:** v1, implemented on branch
`feat/driver-app-parity` (migration V82) on top of the carrier portal (ADR-018, V57; V70 addendum;
ADR-019). **ADR-044 (V96, additive):** driver logins (`CARRIER_DRIVER`), trips visible before they are
dispatched («Próximos»), and «Iniciar viaje» (§2b). **ADR-045 (V97, additive):** the route on a map and
the driver reordering their pending stops (§2c). The web portal (`frontend/tms-web/src/pages/portal`) is a client of exactly these endpoints;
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
* **Who may call.** A user whose membership in the company has a `carrier_id`, with one of two roles
  (ADR-044):

  | Role | Membership | Sees | Permissions |
  |---|---|---|---|
  | `CARRIER_OPERATOR` | carrier, no driver | **every** trip assigned to the carrier | `portal.trip:read`, `portal.document:report`, `portal.stop:execute`, `portal.delivery:report`, `portal.invoice:read` |
  | `CARRIER_DRIVER` | carrier **and one fleet driver** of that carrier | **only the trips whose `driver` is that driver** | the same, **without** `portal.invoice:read` |

  The carrier and the driver are resolved **server-side** from the membership, never from the request.
  A driver login is created by the shipper's administrator («Usuarios › Invitar»: carrier + driver); one
  fleet driver has at most one active login. Permissions used here: `portal.trip:read` (reads, device
  registration), `portal.stop:execute` (start, stop actions, incidents, chat, load check, location
  proposals, positions, the driver assistant §7b), `portal.delivery:report` (delivery result + POD + COD).
* **Bootstrap.** `GET /api/v1/me` returns the user, their companies and the permissions per company.
  Pick the company whose membership carries the carrier; send its id as `X-Company-Id`. Each company
  carries `carrierId`, `carrierName` and - for a driver login - `driverId` and `driverName` (ADR-044); show
  «Conductor: <driverName>» and hide invoices when `portal.invoice:read` is absent.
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
| 404 | `resource-not-found` | The trip is not one **you can see** - another carrier's, **another driver's** (for a driver login), a draft or cancelled one - same answer for "does not exist"; or the stop/order/message is not on it. | No. |
| 409 | `conflict` | State does not allow it (trip not `IN_TRANSIT`, stop not reached, load already confirmed, load check required first, proposal already reviewed, a start the office's dispatch checks refuse). | No. |
| 409 | `dispatch-requires-external-confirmation` | «Iniciar viaje» in a company whose dispatch mode is `EXTERNAL_REQUIRED`: only the warehouse/ERP dispatches (§2b). | No. |
| 409 | `driver-start-disabled` | «Iniciar viaje» in a company that does not let drivers start trips (§2b). | No. |
| 409 | `stop-reorder-disabled` | Reordering stops in a company where the driver follows the office's order (§2c). | No. |
| 409 | `stop-reorder-not-on-road` | Reordering stops of a trip that is not `IN_TRANSIT` (§2c). | No. |
| 409 | `stop-sequence-changed` | The trip moved on since the order was computed: stale `tripVersion`, or a stop was reached/closed (§2c). | No: reload the route and decide again. |
| 409 | `cod-feature-disabled` | A cash-on-delivery option the company has not switched on: a collection after a `FAILED` delivery, or anything about collection tasks (§3.3, §3.4). | No. |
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

## 2. Trips (existing, ADR-018 / V70 - relied on; visibility changed by ADR-044)

**Which trips (ADR-044).** A trip is visible once its plan is binding - status `CONFIRMED`,
`READY_FOR_DISPATCH`, `IN_TRANSIT` or `COMPLETED` - **with or without a warehouse dispatch** (before
ADR-044 only trips a warehouse had dispatched were listed, so a company without a warehouse integration
showed nothing). Never `DRAFT` or `CANCELLED`. An operator sees every such trip of the carrier; a driver
only the ones assigned to them.

| Method | Path | Permission | Notes |
|---|---|---|---|
| GET | `/portal/trips?days=14&pendingOnly=false` | `portal.trip:read` | My trips (`days` 1..90): the upcoming ones planned within the window first, then the departed ones newest first. Each item carries `phase` and `plannedDepartureAt` (below). |
| GET | `/portal/trips/{tripId}` | `portal.trip:read` | One trip: stops in sequence, each with `executionStatus`, `allowedExecutionTransitions`, contact, `latitude/longitude`, `orders` (with `lines` and the recorded `delivery`) and `documents`; plus `incidents`, `evidenceEnabled`, (ADR-037, additive) `routeChange` - `{changedAt, source, baselineKm, resultKm}` when the stops were reordered after departure, else null: show «La oficina reordenó tus paradas» unless `source` is `DRIVER` (ADR-045: the driver did it, or the office approved the driver's proposal) and keep following `stops`, which already come in the new order - and (ADR-044) `start`, below. |
| POST | `/portal/trips/{tripId}/start` | `portal.stop:execute` | «Iniciar viaje» (§2b). |
| GET | `/portal/trips/{tripId}/route` | `portal.trip:read` | The trip on a map: stops with ETAs, legs, last position, road `geometry` when available, `reorder` (§2c, ADR-045). |
| POST | `/portal/trips/{tripId}/stop-sequence/preview` | `portal.stop:execute` | Impact of a new order of the pending stops; writes nothing (§2c). Online only. |
| PUT | `/portal/trips/{tripId}/stop-sequence` | `portal.stop:execute` | Save (FREE) or propose (APPROVAL) the new order; `Idempotency-Key` + `tripVersion` (§2c). Online only. |
| POST | `/portal/trips/{tripId}/stops/{stopId}/arrive` | `portal.stop:execute` | JSON `{"occurredAt": "...", "notes": null, "latitude": -12.05, "longitude": -77.04}` (position optional, both or neither). |
| POST | `/portal/trips/{tripId}/stops/{stopId}/service` | `portal.stop:execute` | `{"occurredAt": "..."}` |
| POST | `/portal/trips/{tripId}/stops/{stopId}/complete` | `portal.stop:execute` | `{"occurredAt": "..."}` |
| POST | `/portal/trips/{tripId}/stops/{stopId}/fail` | `portal.stop:execute` | `{"occurredAt": "...", "exceptionType": "CUSTOMER_CLOSED", "notes": "..."}` |
| POST | `/portal/trips/{tripId}/incidents` | `portal.stop:execute` | `{"tripStopId": null, "exceptionType": "TRAFFIC_DELAY", "occurredAt": "...", "notes": "..."}` |
| POST (multipart) | `/portal/trips/{tripId}/documents/{documentId}/report` | `portal.document:report` | Document delivery (ADR-018): `status`, `reasonCode`, `remark`, `reportedAt`, `photos[]`, `signature`. |

Stop actions and deliveries are accepted only while the trip is `IN_TRANSIT` (`409` otherwise), and
only the transitions in `allowedExecutionTransitions`. They all answer with the whole portal trip
(same shape as `GET /portal/trips/{tripId}`), so the app can replace its cached copy.

**List item fields added by ADR-044** (in `GET /portal/trips` and in `trip` of the detail):

| Field | Meaning |
|---|---|
| `phase` | `UPCOMING` (`CONFIRMED` / `READY_FOR_DISPATCH`: «Próximos»), `ON_ROAD` (`IN_TRANSIT`: «En ruta»), `FINISHED` (`COMPLETED`: «Finalizados»). Group the list by it. |
| `plannedDepartureAt` | The plan's departure, or null. Show it on upcoming trips («Sale 08:00»). |
| `dispatchedAt` | When it left: the warehouse/ERP dispatch time, else the departure TMS recorded (office, override or **driver**). `null` while upcoming. |

**An upcoming trip** is read-only: its stops, orders and documents can be shown (and cached for offline
use - the web portal caches the detail and load check of up to 10 upcoming trips each time it reads the
list online), the chat (§5) and the load check (§4) work, but every stop action answers `409` until the
trip is on the road. Starting it is §2b.

## 2b. Start the trip - «Iniciar viaje» (ADR-044, V96, new)

The driver dispatches their own trip: it becomes `IN_TRANSIT` exactly as if the office had dispatched it
(the same events to the warehouse/ERP, the customer's «despachado» message, the live map), recorded as
`dispatch_source = DRIVER` with the driver's user as the person who dispatched.

### When it is possible: `start` in the trip detail

`GET /portal/trips/{tripId}` carries `start` **only while the trip is upcoming** (`null` otherwise):

```json
"start": {
  "allowed": false,
  "blockers": ["LOAD_CHECK_REQUIRED"],
  "dispatchMode": "MANUAL",
  "loadCheckMode": "REQUIRED"
}
```

| `blockers[]` value | Show (the web portal's text) | Cleared by |
|---|---|---|
| `EXTERNAL_CONFIRMATION_REQUIRED` | «La empresa exige la confirmación del almacén/ERP para despachar» | Nothing the driver can do: dispatch mode `EXTERNAL_REQUIRED`. Hide or disable the button. |
| `DRIVER_START_DISABLED` | «El inicio de viaje por el conductor está deshabilitado» | The office turning «Permitir que el conductor inicie el viaje» on. |
| `NO_VEHICLE` | «El viaje no tiene vehículo asignado» | The office. |
| `NO_DRIVER` | «El viaje no tiene conductor asignado» | The office. |
| `LOAD_CHECK_REQUIRED` | «Confirma la carga antes de iniciar» | Submitting the load check (§4) - allowed on an upcoming trip. |

`allowed: true` means none of these applies. The office's dispatch checks (vehicle in maintenance,
licence expired, a compliance document missing, the vehicle or driver busy on another trip, an order on
hold) are evaluated when the driver taps, and refuse with `409 conflict` and the office's sentence in
`detail`.

### The request

`POST /portal/trips/{tripId}/start` - JSON, `portal.stop:execute`, header `Idempotency-Key` required
(§1.3; receipt action `TRIP_START`).

```json
{ "startedAt": "2026-12-02T07:58:10-05:00", "latitude": -12.0464, "longitude": -77.0428, "odometerKm": 120345.6 }
```

| Field | Rule |
|---|---|
| `startedAt` | Optional. When the driver tapped «Iniciar viaje» (the phone's time; keep it through the offline queue). Null = now. More than 5 minutes ahead of the server is `400`; before the trip was confirmed / made ready is `400`. |
| `latitude` / `longitude` | Optional, both or neither (`400` for half). Kept on the departure's timeline entry; decides nothing (ADR-007). |
| `odometerKm` | Optional, `0..9 999 999`, kept with one decimal on the trip (`start_odometer_km`). |

Answer `200`: the whole portal trip, now `status: IN_TRANSIT`, `phase: ON_ROAD`, `start: null`. Start
sharing positions (§7) from here.

| HTTP | `code` | Meaning |
|---|---|---|
| 200 | - | Started. **Also** when the trip was already `IN_TRANSIT` / `COMPLETED` - the warehouse/ERP or the office dispatched it first ("first dispatch wins"): the current trip is returned and nothing is recorded. Remove the queued entry. |
| 400 | `validation-failed` / `malformed-request` | Missing/oversized `Idempotency-Key`, half a coordinate, negative odometer, a future `startedAt`. Do not retry. |
| 404 | `resource-not-found` | Not a trip you can see (another driver's trip included). |
| 409 | `dispatch-requires-external-confirmation` | The company dispatches only by warehouse/ERP confirmation. Do not retry. |
| 409 | `driver-start-disabled` | The company does not let drivers start trips. Do not retry. |
| 409 | `conflict` | No vehicle / no driver, the REQUIRED load check missing, an office dispatch check failed (`detail` says which), or the trip is no longer startable. Do not retry as is. |
| 409 | `idempotency-key-reused` | The key was used for another action. |
| 423 | `tenant-suspended` | Retry later. |

**Offline.** Queue «Iniciar viaje» like a stop action, in the trip's ordered lane: **before** that trip's
arrivals and deliveries (which the server refuses until the trip is on the road) and **after** a load
check queued for it. Show the trip as «En ruta (pendiente de sincronizar)» while it waits; if the server
refuses it (`4xx`), put the trip back in «Próximos» and show the reason.

**HYBRID.** If the warehouse/ERP confirmation arrives after the driver's start it is reconciled, never
applied twice; the driver's departure stands (ADR-013 §3).

**V82:** with the company's load check `REQUIRED`, the four stop actions answer
`409 conflict` ("Confirm the load of trip ... before starting its stops.") until the load check of
section 4 exists. Read the mode from `GET .../load-check` and gate the UI.

---

## 2c. The route on a map and the order of the pending stops (ADR-045, V97, new)

The driver sees the trip on a map - origin, numbered stops coloured by status, the truck's last position,
the line of the route - and, **while the trip is on the road**, may reorder the stops still pending. How
much the driver decides is the company's setting `driverStopReorder` (office: «Configuración › App del
conductor»):

| Mode | What «Guardar» does |
|---|---|
| `FREE` (default) | The order is applied at once - the trip's stops are renumbered, `sequenceSource` becomes `DRIVER`, the ETAs are recomputed from the truck, customers whose ETA moved past the company's threshold are told (ADR-032), and the office reads a message from the driver in the trip chat (§5) with the new order and the km. |
| `APPROVAL` | A **proposal** is sent: nothing moves until the office approves it (then it is applied exactly as `FREE`, still `DRIVER`, with the approver recorded) or rejects it with a reason. The driver reads the answer in the chat and in `reorder.proposal` of the route. A newer proposal replaces a pending one. |
| `DISABLED` | The driver follows the office's order; `PUT` answers `409 stop-reorder-disabled`. |

**Rules, whatever the mode.** Only `PENDING` stops move. The stops already resolved, and the one the truck
is at (`ARRIVED`/`IN_SERVICE`), stay in front, in their order, and are **not sent**. Only while the trip is
`IN_TRANSIT`: before departure the plan - and the warehouse's loading order - belong to the office
(`409 stop-reorder-not-on-road`).

**Online only.** Reordering needs the server's impact (preview) and the trip version, so it is **not**
queued offline: disable «Cambiar orden» without signal and say why. The map itself may be shown from the
last cached `GET .../route`.

### 2c.1 Read the route

`GET /portal/trips/{tripId}/route` - `portal.trip:read`, same visibility as §2 (a driver gets `404` for
another driver's trip).

```json
{
  "tripId": "6f0...", "shipmentNumber": "SH-000123", "status": "IN_TRANSIT", "phase": "ON_ROAD",
  "tripVersion": 14,
  "origin": { "name": "CD Lurín", "latitude": -12.27, "longitude": -76.87 },
  "stops": [
    { "stopId": "91c...", "sequence": 1, "status": "COMPLETED", "movable": false,
      "locationCode": "CLI-0042", "locationName": "Bodega San Martín", "address": "Av. Perú 123",
      "latitude": -12.05, "longitude": -77.04, "windowStart": "09:00:00", "windowEnd": "12:00:00",
      "contactName": "Rosa Pérez", "contactPhone": "+51 987 654 321",
      "plannedArrivalAt": "2026-12-02T09:40:00-05:00",
      "eta": { "arrivalAt": "2026-12-02T09:40:00-05:00", "departureAt": "2026-12-02T09:55:00-05:00",
               "source": "MEASURED_ROUTE", "missesWindow": false, "basis": "PLANNED" } },
    { "stopId": "a7e...", "sequence": 2, "status": "PENDING", "movable": true, "...": "...",
      "eta": { "arrivalAt": "2026-12-02T11:05:00-05:00", "departureAt": "2026-12-02T11:20:00-05:00",
               "source": "FALLBACK", "missesWindow": false, "basis": "LIVE" } }
  ],
  "position": { "latitude": -12.06, "longitude": -77.03, "recordedAt": "2026-12-02T10:58:00-05:00" },
  "start": { "source": "LIVE_POSITION", "label": null, "latitude": -12.06, "longitude": -77.03,
             "at": "2026-12-02T11:00:00-05:00" },
  "legs": [ { "fromStopId": null, "toStopId": "91c...", "distanceKm": 31.2, "travelMinutes": 48,
              "provenance": "ROAD" } ],
  "distanceKm": 58.7, "provenance": "ROAD",
  "geometry": { "encoding": "polyline6", "polyline": "~kgxUbcvupC...", "provider": "OSRM_DRIVING" },
  "sequenceSource": "DRIVER", "sequenceChangedAt": "2026-12-02T10:30:00-05:00",
  "reorder": { "mode": "FREE", "allowed": true, "blockers": [], "requiresApproval": false, "proposal": null }
}
```

| Field | Meaning |
|---|---|
| `tripVersion` | Send it back on `PUT .../stop-sequence`. |
| `stops[].movable` | `true` for a `PENDING` stop of a trip on the road: the ones a reorder sends. |
| `stops[].plannedArrivalAt` | The arrival the office last stamped on the stop (ADR-011); null when none. |
| `stops[].eta` | The best estimate now. `basis: LIVE` - on the road, a pending stop measured from the truck (§`start`); `PLANNED` - the stamped one. `source: FALLBACK` means a straight-line leg was used: show it as approximate («llegada aprox.»). `null` = no estimate (a leg could not be measured): show a gap, never invent a time. |
| `legs[]` | Origin → first stop → ... → last stop in the current order, from TMS's routing port (ADR-010) with `provenance` `ROAD` (a road provider) or `ESTIMATE` (straight line). Null figures when a point has no coordinates. |
| `position` | The truck's last reported position (any source: this phone, the GPS provider); null when none. |
| `start` | Where the live ETAs are measured from (ADR-037: `AT_STOP`, `LIVE_POSITION` < 30 min, `LAST_STOP`, `ORIGIN`); null before departure. |
| `geometry` | The street line through origin and stops, **only when the deployment runs a road provider** (OSRM). `encoding` `polyline6`: Google's encoded-polyline algorithm at **6** decimals (Android: `PolyUtil.decode` from `android-maps-utils` works at 5 - divide by 10 or decode with precision 6). **`null`**: draw straight dashed lines between the points and say «líneas rectas, no siguen las calles». The line is for display only; km and ETAs never come from it. |
| `sequenceSource` | Who chose the current order: `OPTIMIZED`, `MANUAL` (the office), `DRIVER`, or null (assignment order). |
| `reorder.allowed` / `blockers[]` | Whether «Cambiar orden» is offered now. `DISABLED` («En esta empresa sigues el orden de la oficina»), `NOT_ON_ROAD` («El orden se puede cambiar cuando el viaje esté en ruta»), `FEWER_THAN_TWO_PENDING` (nothing to reorder). |
| `reorder.requiresApproval` | `true` in `APPROVAL`: label the button «Enviar propuesta». |
| `reorder.proposal` | The trip's newest proposal - `{id, status: PENDING|APPROVED|REJECTED|SUPERSEDED, stopIds, createdAt, decidedAt, decisionReason}` - or null. Show «Esperando a la oficina» / the rejection reason. |

### 2c.2 Preview: what the new order would do (writes nothing)

`POST /portal/trips/{tripId}/stop-sequence/preview` - `portal.stop:execute`.

```json
{ "stopIds": ["a7e...", "c33...", "b19..."] }
```

`stopIds`: **every** `PENDING` stop, once, in the new order. The answer measures both orders from where the
truck is, with the office's own machinery (ADR-037: routing port, ADR-011 ETA engine):

```json
{
  "tripId": "6f0...", "tripVersion": 14, "mode": "FREE", "requiresApproval": false, "changed": true,
  "start": { "source": "LIVE_POSITION", "...": "..." }, "provenance": "ESTIMATE",
  "before": { "stopIds": ["..."], "distanceKm": 26.6, "drivingMinutes": 50, "totalMinutes": 80,
              "windowViolations": 0, "unscheduledStops": 0,
              "stops": [ { "stopId": "a7e...", "sequence": 2, "locationName": "...", "windowStart": "09:00:00",
                           "windowEnd": "12:00:00", "legKm": 5.1, "legMinutes": 11,
                           "etaArrivalAt": "...", "etaDepartureAt": "...", "missesWindow": false } ] },
  "after":  { "...": "same shape" },
  "deltaKm": 2.7, "deltaMinutes": 5, "windowsNewlyAtRisk": ["c33..."]
}
```

Show «Recorrido 26,6 km → 29,3 km (+2,7 km)», the minutes, and the stops in `windowsNewlyAtRisk` («Llegarías
fuera de ventana a ...») before letting the driver save. Same `409`/`400` answers as the save (no version
check).

### 2c.3 Save (FREE) or propose (APPROVAL)

`PUT /portal/trips/{tripId}/stop-sequence` - `portal.stop:execute`, header **`Idempotency-Key`** required
(receipt action `STOP_REORDER`).

```json
{ "stopIds": ["a7e...", "c33...", "b19..."], "tripVersion": 14 }
```

Answer `200`:

```json
{ "outcome": "APPLIED", "proposalId": null, "route": { "...": "the route of 2c.1, as it is now" } }
```

`outcome`: `APPLIED` (FREE: the trip follows it now; `route.tripVersion` moved), `PROPOSED` (APPROVAL:
`proposalId` set, nothing moved yet) or `REPLAYED` (the same key again: nothing was done twice - the current
route is returned). Generate a new key per «Guardar» tap and reuse it only to retry that same tap after a
network failure.

| HTTP | `code` | Meaning |
|---|---|---|
| 400 | `malformed-request` / `validation-failed` | No `Idempotency-Key`, no `tripVersion`, `stopIds` empty, repeating a stop, or naming one that is not on this trip. |
| 404 | `resource-not-found` | Not a trip you can see. |
| 409 | `stop-reorder-disabled` | `driverStopReorder = DISABLED`. Hide the feature. |
| 409 | `stop-reorder-not-on-road` | The trip is not `IN_TRANSIT` (not started, or finished). |
| 409 | `stop-sequence-changed` | `tripVersion` is stale, or `stopIds` is not today's pending set (a stop was reached or closed meanwhile). Reload `GET .../route` and let the driver decide again. |
| 409 | `idempotency-key-reused` | The key was used for another action. |
| 423 | `tenant-suspended` | Retry later. |

**What the office sees.** FREE: a chat message written as the driver («Reordené mis paradas pendientes.
Nuevo orden: 1. ... · llegada aprox. 10:35 ... Recorrido pendiente: 26,6 km → 22,1 km») - the office's
unread badge and bell light up - and «Orden cambiado por el conductor» on the trip. APPROVAL: the proposal
in the trip workspace with «Aprobar» / «Rechazar», and a chat message «Propongo un nuevo orden ...». The
office's answer comes back as an office message («La oficina aprobó el orden que propusiste ...» or «La
oficina rechazó el orden que propusiste: <motivo> ...»). The portal's «La oficina reordenó tus paradas»
banner (`routeChange`) is **not** shown when `source` is `DRIVER`.

**Not told:** the warehouse (ADR-037 §2 - a WMS ignores plan events once the load is shipped).

### 2c.4 Navigation and contact, per stop (deep links)

Turn-by-turn navigation is delegated to the apps the driver already uses; TMS sends no coordinates to them
beyond the link the driver taps.

| Button | Link |
|---|---|
| «Google Maps» | `https://www.google.com/maps/dir/?api=1&destination={lat},{lon}` (Android: the same URL opens the Maps app; `google.navigation:q={lat},{lon}` starts navigation directly) |
| «Waze» | `https://waze.com/ul?ll={lat},{lon}&navigate=yes` |
| «WhatsApp» | `https://wa.me/{digits}` - the stop's `contactPhone` with everything but digits removed; the web portal completes a 9-digit Peruvian mobile (starts with 9) with `51`. Only when the stop has a phone. |
| «Llamar» | `tel:{contactPhone with only digits and +}` |

**Android map.** The app may draw the route with the Google Maps SDK for Android (markers from `origin`,
`stops`, `position`; the polyline from `geometry` when present, straight dashed lines otherwise). Confirm
the SDK's pricing for the deployment; TMS does not depend on it.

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
your trip.

**Collecting on a failed delivery (V98, ADR-046).** Each `cashOnDelivery` block also carries
`collectOnFailedDelivery` (boolean, the company switch, default `false`). When `true`, a payment may also be
recorded - with the delivery (`result=FAILED` plus the `collection*` fields) or on its own - for an order
whose delivery at this stop is `FAILED` (the customer pays although the goods were refused). The ceiling still
holds. When `false`, such a payment is `409 cod-feature-disabled`; `REJECTED` and `NOT_ATTEMPTED` are always
`409 conflict`. If the office later turns a delivery from `DELIVERED` into `FAILED`, the payments stay and the
office sees them flagged («Cobro observado»).

**`remaining` counts every carrier (V98, E12).** `paid + onCredit` and `remaining` include payments of the order
recorded on any trip - another carrier's earlier attempt included - although the app only lists this trip's
`collections`. Two payments of the same order, on one trip or two, are serialised on the server (E13): the
second one is checked against the first. A replay with the same key answers the current trip and records nothing; the same key on
another action is `409`.

**Offline.** Queue it in the same ordered outbox as the delivery so it replays **after** it; keep the key
of the entry across retries. Show a queued payment as collected «pendiente de sincronizar».

**What the office sees** (§8): expected vs collected per trip, driver and day, differences, the vouchers,
and the cash hand-over («liquidación de caja»): one person records the count, another confirms it.

### 3.4 Collection tasks - a debt collected at a stop without a delivery (V98, ADR-046, new)

Only when the company switched on «tareas de cobro» (`cod_collect_without_delivery`). A task is something the
customer owes without a delivery today - an earlier invoice, a receipt, a debit note - put on the trip that stops
at the customer by the office or the ERP. TMS records the payment; it moves no money.

**Read.** Each `stops[]` of `GET /portal/trips/{tripId}` carries `collectionTasks` (`[]` when the switch is off or
none is on this stop):

```json
"collectionTasks": [
  {"taskId": "…", "customerName": "Bodega Doña Rosa", "documentType": "INVOICE", "documentNumber": "F001-123",
   "currency": "PEN", "amount": 300.00, "acceptedMethods": ["CASH", "YAPE_PLIN"], "dueDate": "2026-11-30",
   "notes": null, "collected": 100.00, "remaining": 200.00, "status": "PARTIAL",
   "collections": [{"id": "…", "kind": "COLLECTION", "method": "CASH", "amount": 100.00, "reference": null,
                    "collectedAt": "…", "hasVoucher": false, "source": "CARRIER_PORTAL"}]}
]
```

`documentType`: `INVOICE` | `RECEIPT` | `DEBIT_NOTE` | `OTHER`. `status`: `OPEN` | `PARTIAL` | `COLLECTED`
(`CANCELLED` tasks are not shown). `collected`/`remaining` count every trip; `collections` are this trip's.
`CREDIT` is never accepted for a task.

**Record a payment.** `POST /portal/trips/{tripId}/stops/{stopId}/collection-tasks/{taskId}/collections` -
`multipart/form-data`, permission `portal.delivery:report`, header `Idempotency-Key` (action `COD_TASK_COLLECT`;
the receipt names the task, so the same key on another task is `409 idempotency-key-reused`). Same parts as
§3.3 (`method`, `amount`, `currency`, `reference`, `notes`, `collectedAt`, `voucher`). Answer: the portal trip.

Errors: `409 cod-feature-disabled` (switch off); `404` the task is not on this stop of this trip (or not your
trip); `409 conflict` the stop has not been reached (record the arrival first), the amount exceeds `remaining`,
the task was cancelled, or the trip is not on the road; `400` method not accepted / other currency / bad amount.
Offline: queue it like an order's payment, after the arrival of its stop.

### 3.5 «Mi caja» - what I collected and what I must hand in (V98, ADR-046, new)

`GET /portal/cash-summary?date=YYYY-MM-DD` (permission `portal.trip:read`; `date` defaults to today in the
company's zone). A **driver** login sees its own trips (`scope: "DRIVER"`); a **carrier operator** every trip
of the carrier (`scope: "CARRIER"`). Trips of that operating day, or that departed that day.

```json
{"date": "2026-12-02", "scope": "DRIVER",
 "totals": [{"currency": "PEN",
             "byMethod": {"cash": 450.00, "transfer": 0, "yapePlin": 80.00, "check": 0, "credit": 30.00},
             "paid": 530.00, "credit": 30.00, "toHandIn": 450.00, "handedIn": 300.00, "pendingHandIn": 150.00,
             "stillToCollect": 120.00}],
 "trips": [{"tripId": "…", "shipmentNumber": "SH-000123", "tripStatus": "IN_TRANSIT", "driverName": "…",
            "currencies": [{"currency": "PEN", "byMethod": {…}, "paid": 530.00, "credit": 30.00,
                            "toHandIn": 450.00, "stillToCollect": 120.00,
                            "handover": {"status": "NOT_COUNTED", "expectedAmount": 300.00,
                                         "handedAmount": 300.00, "outstanding": 150.00}}],
            "stops": [{"stopId": "…", "sequence": 1, "destinationName": "Bodega Doña Rosa",
                       "items": [{"kind": "ORDER", "id": "…", "label": "PED-0001", "customerName": "…",
                                  "currency": "PEN", "amount": 150.00, "collectedHere": 150.00, "remaining": 0,
                                  "deliveryResult": "DELIVERED",
                                  "collections": [{"method": "CASH", "amount": 150.00, "reference": null,
                                                   "collectedAt": "…"}]}]}]}]}
```

`toHandIn` = cash + cheques (what the driver holds); `handedIn` = what the office counted in confirmed
hand-overs; `pendingHandIn` = cash and cheques in no confirmed count. `handover.status`: `NOT_COUNTED` (cash not
yet counted - including what was collected after a confirmed count, which the office hands in with a
**supplementary** count), `PENDING` (counted, waiting for the second person) or `CONFIRMED`. `stillToCollect`
is what the orders (handed over, pending, or failed when the company allows it) and the tasks still ask.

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
`Idempotency-Key` required. The trip must be `CONFIRMED`, `READY_FOR_DISPATCH` (at the dock, before
«Iniciar viaje» - ADR-044) or `IN_TRANSIT` (before the first stop).

| Part | Type | Rule |
|---|---|---|
| `checkedAt` | ISO-8601 | When the driver confirmed. Optional (now). |
| `notes` | text ≤1000 | Optional. |
| `discrepancies` | JSON text | `[]` (or absent) = everything as planned. Else up to 200 items `{"orderId", "orderLineId"?, "kind", "quantity"?, "reason"}`: `orderId` must be on this trip, `orderLineId` (optional) a line of that order (from `stops[].orders[].lines[].orderLineId`), `kind` `MISSING`/`EXTRA`/`DAMAGED`, `quantity` > 0 optional, `reason` 1..300 chars required. |
| `photo` | file, 0..1 | Photo of the loaded truck. |

Build the checklist from `GET /portal/trips/{tripId}`: every `stops[].orders[]` with its quantities
and `lines`, and the `documents` of each stop. Answer: the same body as 4.1. Errors: `400` (invalid
discrepancy, mode `OFF`), `404` (not your trip), `409` (`conflict`: trip completed, or the trip
already has a check), `409 idempotency-key-reused`. With the mode `REQUIRED`, the check is also what
clears `LOAD_CHECK_REQUIRED` from «Iniciar viaje» (§2b).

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
| `GET/PUT /admin/companies/current/driver-app` `{"loadCheckMode": "OFF|OPTIONAL|REQUIRED", "driverCanStartTrip": true, "driverStopReorder": "FREE|APPROVAL|DISABLED"}` (ADR-044/ADR-045; the last two optional on PUT: absent keeps the current value) | `iam.company:read` / `:manage` |
| `GET /planning/trips/{tripId}/stop-sequence-proposals` (who chose the order, the driver's proposals newest first, each with `applicable`), `POST .../{proposalId}/approve` `{"version": 14}` (version optional; re-validated, applied as `DRIVER`, approver recorded; `409 stop-reorder-proposal-closed` / `stop-sequence-changed` / `stop-reorder-not-on-road`), `POST .../{proposalId}/reject` `{"reason": "..."}` (required, ≤500) (ADR-045) | `planning.trip:read` / `planning.trip:manage` |
| `POST /admin/users` `{email, fullName, roleCodes:["CARRIER_DRIVER"], carrierId, driverId}`, `PUT /admin/users/{id}/roles` `{roleCodes, driverId}` (ADR-044: create / switch a driver login) | `iam.membership:manage` |
| `GET /planning/trips/{tripId}/exceptions/{exceptionId}/evidence`, `GET .../evidence/{id}/content` (V88, incident videos) | `planning.trip:read` |
| `GET /cash-on-delivery`, `/export`, `/trips/{tripId}`, `.../collections/{id}/voucher` (V93, «Cobranza en ruta») | `settlement.invoice:read` |
| `POST /cash-on-delivery/trips/{tripId}/stops/{stopId}/orders/{orderId}/collections`, `.../orders/{orderId}/adjustments`, `.../trips/{tripId}/handovers` | `settlement.payment:record` |
| `POST /cash-on-delivery/handovers/{id}/confirm|reject` (four eyes: never whoever recorded the count) | `settlement.payment:confirm` |
| `GET/PUT/DELETE /orders/{orderId}/cash-on-delivery` (the order's terms) | `orders.order:read` / `:manage` |

A carrier user calling these gets `403`.

---

## 9. Isolation guarantees

* The carrier (and, for a driver login, the driver) comes from the membership; an operator only ever
  reaches trips assigned to its carrier, a driver only trips assigned to its carrier **and** to that
  driver, and only once the plan is binding (`CONFIRMED` onwards, ADR-044). Everything else is one `404`.
* ADR-044: `tms.current_driver_id()` narrows the trip's own RESTRICTIVE policy for a driver session; every
  table below defers to `tms.trip`, so a driver's transaction cannot read or write another driver's rows
  even with a missing predicate in code (proved by `DriverStartedTripIntegrationTest`).
* In the database, every table behind these endpoints (`trip_message`, `trip_load_check`,
  `trip_load_check_line`, `location_position_proposal`, and V70's execution tables) has a RESTRICTIVE
  row-level policy keyed on `tms.current_carrier_id()`: even a missing predicate in code could not
  return another carrier's rows (proved by `DriverAppParityIntegrationTest`).
* V93: `order_cash_on_delivery` (read only, the orders of your trips), `cod_collection` (read and insert
  `COLLECTION` rows of your trips; never update, delete or correct) and `cod_handover` (read only) carry the
  same RESTRICTIVE policy (proved by `CashOnDeliveryIntegrationTest`).
* V97 (ADR-045): `stop_sequence_proposal` carries the same RESTRICTIVE policy, deferring to `tms.trip` - a
  driver reads and writes only the proposals of their own trips, and can change only a proposal's decision
  columns (proved by `DriverStopReorderIntegrationTest`).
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
| `TRIP_DISPATCHED` | «Nuevo viaje»: a trip reached you - its plan was confirmed, a driver was assigned, or it was dispatched by any source (ADR-044; the name is kept from V88). Once per trip, carrier and assigned driver: the dispatch after a confirmation does not ring again; a newly assigned driver is told. | `tripId`, `pushId` | Open the trip |
| `CHAT_MESSAGE` | The office wrote in the trip chat. Body = the message (cut at 140 chars) or «Te enviaron una foto.» | `tripId`, `pushId` | Open the chat (section 5) |
| `STOPS_RESEQUENCED` | The office changed the order of the stops of a trip you already see. | `tripId`, `stopId` (the next outstanding stop, when known), `pushId` | Re-read the trip, show the next stop |

Android specifics: `android.priority = HIGH`, `android.notification.channel_id = "tms_driver"` (create
that channel at startup, importance HIGH), `collapse_key = <type>-<tripId>` (a newer push of the same
kind for the same trip replaces the older one). All `data` values are strings. Treat unknown `type`
values as "open the trip list" - new types may be added.

### 11.4 Who receives

The phones of the people who can see the trip (ADR-044): every active **operator** login of the trip's
carrier (`CARRIER_OPERATOR`, no driver) and the active **driver** login linked to the trip's assigned
driver - resolved when the push is sent, so a reassignment rings the new driver. Another driver of the
same carrier is never rung. A trip rings only once the portal can show it (`CONFIRMED` onwards), so a tap
never lands on "trip not found".
