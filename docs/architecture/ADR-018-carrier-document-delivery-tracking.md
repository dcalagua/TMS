# ADR-018 - Carrier portal and document delivery tracking

**Status:** Accepted (product owner, 2026-10-12). Implemented with V57.
**Date:** 2026-10-12
**Amended by ADR-044 (V96, 2026-12-02):** section 3's visibility no longer needs a warehouse dispatch (a trip
is visible from `CONFIRMED`); a second carrier role, `CARRIER_DRIVER` (role level `DRIVER`), sees only the
trips assigned to its fleet driver (`membership.driver_id`, `tms.current_driver_id()`);
`POST /portal/trips/{id}/start` lets the driver dispatch.
**Supersedes in part:** ADR-016 (its proposal is approved in the carrier-scoped variant below),
ADR-015 section 5 (document delivery tracking, previously proposed and not implemented).
**Constrained by:** ADR-001, ADR-003, ADR-005 (tenant RLS), ADR-006 (evidence store), ADR-009 (order
execution lifecycle), ADR-013 (external dispatch), ADR-015 (logistics documents)

## Context

The operation needs to follow the paperwork that travels with a shipment - invoices, delivery notes,
GREs - to the customer and back: was each document handed over, refused, or not delivered, and did
the signed copy come back to the office. The people who know are the carrier's, so the carrier must
be able to report it from a phone, and the office must be able to watch it.

ADR-015 stored the documents and linked them to orders. ADR-016 described a carrier identity and left
it blocked on a security decision. Both decisions were taken by the product owner on 2026-10-12:

| Question | Decision |
|---|---|
| Who reports | Users of the carrier company. One user per driver is deferred. |
| What a carrier user sees | The trips **assigned to their carrier** (`trip.carrier_id`), nothing else. |
| When a trip becomes visible | When the warehouse system's dispatch (ADR-013) arrives for it through the integration. |
| Unit tracked | One document on one trip. A split order's document is tracked on every trip that carries part of it. |
| States | `PENDING`, `DELIVERED`, `REJECTED`, `NOT_DELIVERED`. **No partial state**: partial is a property of the goods, which ADR-009 already records. |
| Evidence | A photo is **mandatory** for `DELIVERED`; a signature is optional. |
| Return of the signed copy | In V1. Confirmed by the office, never by the carrier. |

## Decision

### 1. Carrier-scoped membership (ADR-016, approved variant)

- `tms.membership.carrier_id` (nullable). A membership with a carrier is a **carrier membership**: it
  must be company-scoped, and the carrier must belong to that company (composite FK).
- `tms.role.scope_level` gains `CARRIER`. The identity query grants a carrier membership the
  permissions of `CARRIER` roles **only**, and grants an ordinary membership **no** `CARRIER` role.
  The pairing is enforced in the one query every request runs (`JdbcIdentityRepository`), the same
  place `ORGANIZATION` roles are kept off company memberships.
- One seeded role, `CARRIER_OPERATOR`, with `portal.trip:read` and `portal.document:report`. It holds
  no planning, order, rate, settlement or master-data permission, so every existing endpoint stays
  closed to a carrier user by `@PreAuthorize`, not by a screen.
- If somebody reaches the same company through an ordinary membership *and* a carrier membership,
  the carrier membership is ignored and the incident logged. The administration screen refuses to
  create that pairing.
- `CompanyScope.carrierId()` carries the carrier into every request. `TenantScopedDataSource`
  publishes it as `tms.carrier_id` beside `tms.company_id`.

### 2. RLS: the carrier as a second boundary (ADR-005's pattern)

`tms.current_carrier_id()` reads the setting. Each table the portal reads gains a **restrictive**
policy that is true for every non-carrier transaction and, for a carrier transaction, only for rows of
that carrier's trips:

- `trip`: `carrier_id = current_carrier_id()`;
- `trip_stop`, `trip_order_assignment`, `external_dispatch`, `document_delivery*`: the row's trip is
  visible (an `EXISTS` on `trip`, which is itself filtered);
- `transport_order`, `logistics_document_order`, `logistics_document`: reachable through an active
  assignment on a visible trip.

Restrictive policies are ANDed with the tenant policy, so they can only narrow. Master data
(destinations, carriers, vehicles) is not narrowed: no carrier permission reaches an endpoint that
lists it, and the portal reads the names it needs through the trip.

### 3. Visibility rule (Java)

A carrier user sees a trip when all hold: same company; `trip.carrier_id` is their carrier; the trip
is not `DRAFT` or `CANCELLED`; and a **current** (not superseded) `external_dispatch` is matched to
it. In `MANUAL` dispatch mode no warehouse document arrives, so nothing is visible: that is the
decision, not a gap. A dispatch whose carrier differs from the plan (`CARRIER_MISMATCH`) stays with
the trip's assigned carrier; the monitor shows the mismatch.

### 4. Document delivery tracking (planning-owned tables)

- `tms.document_delivery`: one row per (trip, document), materialised as `PENDING` with a snapshot of
  the document's identity (type and number, which are immutable under ADR-015's unique key). Carries
  the current status, reason, remark, when it happened (`reported_at`, the carrier's time), who
  recorded it, and the office's return confirmation.
- `tms.document_delivery_order`: the orders of the trip the document covers.
- `tms.document_delivery_event`: append-only history - `REPORTED` (with status) and `RETURNED`. The
  carrier may correct a report until the office confirms the return; each correction is a new event.
- `tms.document_delivery_evidence`: photos and signatures, in ADR-006's private store through
  `EvidenceStoragePort`, bytes first and row second (as `DeliveryEvidenceService`). Never a URL.

Rows are materialised when a dispatch is matched to a trip (`ExternalDispatchService`) and when a
document is linked to an order that is already on a dispatched trip (a `LogisticsDocumentLinkListener`
declared in `shared` and implemented by planning, so `orders` does not depend on `planning`). V57
backfills trips dispatched before it.

Reasons for `REJECTED` / `NOT_DELIVERED`: `CUSTOMER_ABSENT`, `CUSTOMER_REFUSED`, `CUSTOMER_CLOSED`,
`ADDRESS_NOT_FOUND`, `DOCUMENT_ERROR`, `GOODS_REJECTED`, `OTHER` (remark required).

**Nothing here moves an order, a stop or a trip.** The monitor compares the document state with the
delivery result of the order on that trip (ADR-009) and flags disagreements; it never resolves them.

### 5. Idempotency

Every portal mutation requires an `Idempotency-Key` header, stored on the event and unique per
(company, user, key). A retry with the same key and target returns the current state without a second
event; the same key on another target is `409`.

### 6. API

Portal (role `CARRIER_OPERATOR`, header `X-Company-Id` as everywhere):

| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/portal/trips?days=14&pendingOnly=false` | `portal.trip:read` |
| GET | `/api/v1/portal/trips/{tripId}` | `portal.trip:read` |
| POST (multipart) | `/api/v1/portal/trips/{tripId}/documents/{documentId}/report` | `portal.document:report` |
| GET | `/api/v1/portal/trips/{tripId}/documents/{documentId}/evidence/{evidenceId}/content` | `portal.trip:read` |

The report form fields: `status`, `reasonCode`, `remark`, `reportedAt` (ISO-8601, optional), files
`photos` (1..5, mandatory for `DELIVERED`) and `signature` (optional).

`pendingOnly=true` («Pendientes», amended 2026-11-16) keeps a trip that has a document still
`PENDING` **or** an order on it (an `ACTIVE` assignment) with no delivery recorded on that trip
(`tms.order_delivery`). Any recorded result counts - delivered, partial, rejected, failed, not
attempted: what is pending is the carrier's report, not a good outcome. The order's lifecycle status
is deliberately not used: per ADR-009 it stays `IN_EXECUTION` until the trip completes, so it would
keep a trip pending after the carrier had recorded every delivery.

Office monitor:

| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/document-deliveries?dateFrom&dateTo&carrierId&status&returned&q&page&size` | `planning.document_delivery:read` |
| GET | `/api/v1/document-deliveries/summary?dateFrom&dateTo&carrierId` | `planning.document_delivery:read` |
| GET | `/api/v1/document-deliveries/{id}` | `planning.document_delivery:read` |
| POST | `/api/v1/document-deliveries/{id}/return` | `planning.document_delivery:return` |
| GET | `/api/v1/document-deliveries/{id}/evidence/{evidenceId}/content` | `planning.document_delivery:read` |

`planning.document_delivery:read` goes to the administrators, PLANNER and VIEWER;
`planning.document_delivery:return` to the administrators and PLANNER.

### 7. Frontend

The portal is its own route set (`/portal`) in the same Vite app, laid out for a phone, with a web
app manifest so it can be installed. Online-first: no offline queue (deferred by decision); the
idempotency key makes a retry on a bad network safe. A user whose selected company is carrier-scoped
is routed to `/portal` and sees no other menu. The monitor is a page of the office application.

## Consequences

- Migration V57: membership carrier scope, the `CARRIER` role level and role, four permissions, the
  four tracking tables, `current_carrier_id()` and the restrictive policies, and the backfill.
- Evidence requires `TMS_EVIDENCE_STORAGE_MODE=LOCAL` (or a later store). With the store disabled a
  document can be reported `REJECTED` / `NOT_DELIVERED` but not `DELIVERED`, and the portal says so.
- A document unlinked from its order after materialisation keeps its tracking row; the monitor shows
  it as it was. Re-linking rules are left to a later ADR if the ERP ever unlinks documents.
- Still deferred: a login per driver, offline capture, issuing a GRE transportista, and any rule that
  makes a document state move an order.

## Addendum (V70, 2026-10-22) - stop execution and proof of delivery from the portal

**Status:** Implemented with V70. Amends section 1 (the carrier role's permissions), section 2 (the
tables under the carrier boundary) and section 6 (the portal API). "Nothing moves an order, a stop or
a trip" (section 4) still holds for the document report; the actions below move a **stop** and record
a **delivery**, exactly as the office does.

### Decision

- **The same rules, not a second implementation.** The portal's execution endpoints go through
  `PortalExecutionService`, which delegates to the office's services in one transaction:
  `TripStopExecutionService` (arrive, start service, complete, fail - the stop's own transition
  table), `TripDeliveryService` (the delivery result per order, its field rules and its quantity
  ceilings), `DeliveryEvidenceService` (photo and signature, bytes first and row second) and
  `TripExceptionService` (incidents). The same events are published, so the warehouse webhook
  `DELIVERY_RESULT_RECORDED` (ADR-025) fires exactly as for an office recording. Skipping a stop stays
  an office decision; the portal does not offer it.
- **Who recorded it.** `TransportEventSource` gains `CARRIER_PORTAL` (`ck_transport_event_source`,
  `ck_order_delivery_source`); a carrier-scoped person is always `CARRIER_PORTAL`, an office person
  `OPERATOR`, a machine `INTEGRATION` (`TransportEventSource.of`, used by both the timeline recorder and
  the delivery row). The office's trip workspace shows "Transportista (portal)" and the person's name
  on the timeline and on each delivery.
- **The window.** A carrier acts only on a trip it can see (section 3) and only while it is
  `IN_TRANSIT`; once the office closes the trip out, corrections are the office's (409 otherwise). A
  delivery needs the stop reached (the office's rule).
- **Permissions.** `portal.stop:execute` (stop moves and incidents) and `portal.delivery:report`
  (delivery result and evidence), both to `CARRIER_OPERATOR` only, both inside the `CARRIER_PORTAL`
  capability. The portal and the office still share no permission.
- **A partial delivery from the door.** The driver enters what the customer refused; the attempt is
  this trip's allocation for the order and the delivery is the attempt less the refusal
  (`PortalDeliveryQuantities`). The office can still correct the row with all nine figures.
- **Evidence.** Optional for every result, and only where `EvidenceStoragePort` is enabled. With the
  store disabled the screen says so and the result is recorded without files; a request that sends
  files anyway is a 400 (not a 503), so the offline queue shows it instead of resending it forever.
- **Idempotency** (section 5). Every execution action requires an `Idempotency-Key`, kept in
  `tms.portal_action_receipt` with the action and its target, unique per (company, user, key), written
  in the action's transaction after the trip's row lock. A replay answers with the current trip and
  records nothing; the same key on another action or target is a 409.
- **Offline** (ADR-019 section 1). The portal's outbox gains a second kind of entry (`EXECUTION`):
  stop moves, deliveries (with their photos and signature as blobs) and incidents, with their key and
  the time the button was tapped. All execution entries of one trip are sent in the order they were
  made - a delivery cannot reach the server before the arrival at its stop - and are shown on the trip
  marked "Pendiente de sincronizar" until they do.

### RLS (V70)

RESTRICTIVE `p_carrier_scope` on `order_delivery`, `transport_event`, `trip_exception` and
`portal_action_receipt` (the row's trip is visible) and on `order_delivery_line` and
`delivery_evidence` (the row's delivery is visible), V57's pattern. A carrier transaction reads and
writes only its own carrier's execution rows; an office transaction is not narrowed.
`CarrierStopExecutionIntegrationTest` proves it as the runtime role, including a refused cross-carrier
insert.

### API (portal, `X-Company-Id` and `Idempotency-Key` on every write)

| Method | Path | Permission |
|---|---|---|
| POST | `/api/v1/portal/trips/{tripId}/stops/{stopId}/arrive` `{occurredAt?, notes?}` | `portal.stop:execute` |
| POST | `/api/v1/portal/trips/{tripId}/stops/{stopId}/service` | `portal.stop:execute` |
| POST | `/api/v1/portal/trips/{tripId}/stops/{stopId}/complete` | `portal.stop:execute` |
| POST | `/api/v1/portal/trips/{tripId}/stops/{stopId}/fail` `{exceptionType, occurredAt?, notes?}` | `portal.stop:execute` |
| POST (multipart) | `/api/v1/portal/trips/{tripId}/stops/{stopId}/orders/{orderId}/delivery` | `portal.delivery:report` |
| POST | `/api/v1/portal/trips/{tripId}/incidents` `{tripStopId?, exceptionType, occurredAt?, notes?}` | `portal.stop:execute` |

The delivery form fields: `result`, `deliveredAt` (defaults to now; dropped for `NOT_ATTEMPTED`),
`receiverName`, `receiverDocument`, `notes`, `refusedWeightKg|VolumeM3|Pallets` (`PARTIAL` only, at
least one), files `photos` (0..5) and `signature`. Every endpoint answers with the portal trip, whose
stops now carry `executionStatus`, `allowedExecutionTransitions`, the actual times and their `orders`
(with the recorded delivery and its `source`), plus the trip's `incidents`.

### Still deferred

A login per driver, automatic arrival from positions (ADR-011), resolving an incident from the portal,
and per-line delivery quantities from the portal (the office and the integration API own
`order_delivery_line`).

## Addendum (V82, 2026-11-30) - driver app parity: chat, load check, field location, POD print

**Status:** Implemented with V82 on `feat/driver-app-parity`. Amends section 2 (four more tables under
the carrier boundary) and section 6 (the portal API). Contract for the native Android client:
`docs/integrations/CARRIER_APP_API_V1.md`. No new permission: the portal reuses `portal.trip:read`
and `portal.stop:execute`; the office reuses `planning.trip:read|execute`,
`masterdata.location:read|manage` and `iam.company:read|manage`.

### Decision

- **Trip chat (`tms.trip_message`).** One thread per trip between the carrier and the office: text up
  to 1000 characters and/or one photo in the evidence store (ADR-006/ADR-020, never a URL), the
  author's app user and side (`CARRIER`|`OFFICE`), the phone's `sent_at`, and one read marker per row
  set by the other side. The message carries its own `Idempotency-Key` (unique per company, author
  and key), so the offline outbox replays it safely. A carrier message raises
  `TRIP_MESSAGE_RECEIVED` keyed on the trip **and the first unread carrier message**, so a burst rings
  once and the office opening the chat resolves it; the next message after that rings again. Both
  sides poll (Realtime stays deferred). The office side is a drawer in the trip workspace with the
  unread count on its button. The author is recorded as the app user (the scope does not carry a
  membership id; app user + company identify the membership).
- **Load check before the first stop (`tms.trip_load_check`, `_line`).** The driver confirms the
  orders of the trip with their quantities and products, optionally with a photo of the loaded truck,
  and notes each discrepancy (`MISSING`|`EXTRA`|`DAMAGED`, per order or per order line, quantity
  optional, reason required). **A check, not a dispatch:** it moves no trip and no order (ADR-009);
  the warehouse dispatch remains the dispatch source (ADR-013). With discrepancies it opens a trip
  exception of the new type `LOAD_DISCREPANCY` through `TripExceptionService` - the office's own door,
  with its timeline entry and `EXCEPTION_OPENED` bell - and links it on the check. One check per trip,
  written once. Per company, `company_settings.load_check_mode`: `OFF`, `OPTIONAL` (default),
  `REQUIRED`. `REQUIRED` makes `PortalExecutionService` refuse the portal's stop actions (`409`) until
  the check exists; the office is never blocked. For claims, `LOAD_DISCREPANCY` suggests `SHORTAGE`.
- **Customer location from the field (`tms.location_position_proposal`).** At a stop the driver sends
  the phone's fresh position and accuracy (and a note) as a **proposal**, with the location's
  coordinates at that moment for comparison. Nothing changes until an office user with
  `masterdata.location:manage` approves it in "Ubicaciones propuestas por conductores" (a map compares
  current vs proposed); approval writes `tms.location` through the new
  `LocationCoordinatesPort` (implemented by masterdata, audited as an `UPDATE` of the location naming
  the proposal). ADR-007/ADR-011 hold: a position informs a person and moves no lifecycle.
- **POD signature.** Already in place since V70: the portal's delivery sheet captures a handwritten
  signature on a canvas (`SignaturePad`) and sends it as the `signature` part, stored as
  `EvidenceType.SIGNATURE`. Short video is **not** added: the evidence store accepts images and PDF,
  and widening it is not trivial (size, transcoding, preview).
- **Printable proof of delivery.** `/trips/{tripId}/stops/{stopId}/pod` ("Constancia de entrega"), a
  print-styled office page like the route sheet: each order's result, receiver, times, the arrival's
  distance to the destination, photos and signature; browser print-to-PDF.
- **Catalogue values without clobbering siblings.** V82 extends `ck_notification_type` and
  `ck_trip_exception_type` from their **current** definition (`pg_get_constraintdef`) instead of
  re-typing the list, so a value added by a sibling migration of the same release is kept.

### RLS (V82)

`p_tenant_company_scope` on the four tables, and RESTRICTIVE `p_carrier_scope`: `trip_message`,
`trip_load_check` and `location_position_proposal` defer to `tms.trip`; `trip_load_check_line` to its
check. Grants: messages, checks and lines are append-only (only `trip_message.read_at` is updatable,
by column grant); proposals are updated once by the review and never deleted.
`DriverAppParityIntegrationTest` proves carrier B can neither read nor write carrier A's rows as the
runtime role, and gets one `404` through the API.

### API (portal; `Idempotency-Key` on every write)

| Method | Path | Permission |
|---|---|---|
| GET | `/api/v1/portal/trips/{tripId}/messages` | `portal.trip:read` |
| POST (multipart `body`, `sentAt`, `photo`) | `/api/v1/portal/trips/{tripId}/messages` | `portal.stop:execute` |
| POST | `/api/v1/portal/trips/{tripId}/messages/read` | `portal.trip:read` |
| GET | `/api/v1/portal/trips/{tripId}/messages/{messageId}/photo` | `portal.trip:read` |
| GET | `/api/v1/portal/trips/{tripId}/load-check` | `portal.trip:read` |
| POST (multipart `checkedAt`, `notes`, `discrepancies` JSON, `photo`) | `/api/v1/portal/trips/{tripId}/load-check` | `portal.stop:execute` |
| GET | `/api/v1/portal/trips/{tripId}/load-check/photo` | `portal.trip:read` |
| GET | `/api/v1/portal/trips/{tripId}/location-proposals` | `portal.trip:read` |
| POST `{latitude, longitude, accuracyM?, note?, capturedAt?}` | `/api/v1/portal/trips/{tripId}/stops/{stopId}/location-proposal` | `portal.stop:execute` |

Office: `GET|POST /api/v1/planning/trips/{tripId}/messages`, `POST .../messages/read`,
`GET .../messages/{id}/photo`, `GET /api/v1/planning/trip-messages/unread`,
`GET /api/v1/planning/trips/{tripId}/load-check[/photo]`,
`GET /api/v1/masterdata/location-proposals?status=`, `POST .../{id}/approve|reject`,
`GET|PUT /api/v1/admin/companies/current/driver-app`.

### Offline (ADR-019 section 1)

The outbox gains a third kind of entry, `DRIVER` (message, load check, location proposal, files as
blobs). It shares the per-trip lane with the `EXECUTION` entries, so a load check made offline is sent
before the arrival that depends on it.

### Still deferred

Push notifications to the phone and live chat (Realtime), video evidence, re-doing a load check,
automatic application of proposals, and a `geo_source` stamp on the location when a proposal is
applied (a sibling branch adds `geo_source` columns in V79; the integrator can set it to a
`DRIVER_PROPOSAL` value in `LocationCoordinatesAdapter`).
