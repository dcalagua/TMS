# ADR-044 - Driver identity, trips visible without a warehouse, and the driver starts the trip

**Status:** Accepted (product owner, decisions D4 and D5, 2026-12-02). Implemented with **V96**.
**Date:** 2026-12-02
**Amends:** ADR-013 (a fourth dispatch source, `DRIVER`), ADR-018 sections 1-3 and 6 (roles, visibility,
the portal API), ADR-039 section 7 and 9 (when «Nuevo viaje» rings, and who).
**Constrained by:** ADR-001, ADR-003, ADR-005 (tenant RLS), ADR-007 (a position never moves a lifecycle),
ADR-009, ADR-019 (offline outbox), ADR-021 (suspension), ADR-032 (customer notices), ADR-033 (live map).
**Contract:** `docs/integrations/CARRIER_APP_API_V1.md` (sections 1, 2, 2b, 9, 11).

## Context

Two gaps stood between the carrier portal and a native Android driver app that mirrors it:

1. **No driver identity.** The only carrier role was `CARRIER_OPERATOR` (V57). Every user of a carrier
   saw all of its trips, every phone of the carrier rang for every trip (ADR-039 section 9 said so), and
   every user could read the carrier's invoices (`portal.invoice:read`, V67). `trip.driver_id` existed,
   but nothing linked a fleet driver to an app user.
2. **No trip without a warehouse.** ADR-018 section 3 made a trip visible to its carrier only once a
   warehouse dispatch (`tms.external_dispatch`) arrived. A company with no warehouse integration -
   dispatch mode `MANUAL`, the default - dispatches from the office, and its drivers never saw a trip.
   Nor could the driver say "I am leaving": departure was an office button or a warehouse document.

## Decision

### 1. A driver login is a carrier membership linked to one fleet driver (D4)

- `tms.membership.driver_id` (nullable). Set only on a carrier membership
  (`ck_membership_driver_requires_carrier`), with a composite foreign key
  `(driver_id, carrier_id, company_id) -> tms.driver (id, carrier_id, company_id)`: the driver belongs to
  the membership's carrier and company. `ux_membership_driver_active`: one fleet driver has at most one
  active login - a push and a "my trips" list must name one person. A driver linked to a login cannot be
  moved to another carrier (`ON UPDATE RESTRICT`, and `DriverService.update` says so first).
- A new role level **`DRIVER`** and the role **`CARRIER_DRIVER`** (`portal.trip:read`,
  `portal.document:report`, `portal.stop:execute`, `portal.delivery:report`; **not**
  `portal.invoice:read`). The identity query (`JdbcIdentityRepository`) pairs levels with memberships in
  the same line that already keeps carrier and office apart:
  `(m.carrier_id IS NULL) = (r.scope_level NOT IN ('CARRIER','DRIVER'))` and
  `(m.driver_id IS NULL) = (r.scope_level <> 'DRIVER')`. A driver login holds driver roles and nothing
  else; an operator login (carrier, no driver) holds carrier roles and no driver role. A role level was
  chosen over a role-name check because the services check permissions, never role names (ADR-013 §4).
- `CompanyScope.driverId()` is resolved server-side with `carrierId()`. `CARRIER_OPERATOR` is unchanged:
  it sees every trip of its carrier.
- **Administration.** «Invitar» takes `carrierId` + `driverId` (ADR-031's invitation flow, unchanged);
  «Roles» of a carrier user takes an optional `driverId` and switches operator/driver with the link. The
  fleet driver screen shows the linked login (`DriverView.linkedUser`, through the new
  `shared.reference.DriverLoginPort`, implemented by `iam`).

### 2. The driver boundary, in Java and in RLS

- **Java.** Every portal read and write - trips, detail, documents, execution, delivery, COD, chat, load
  check, location proposals, positions, the AI assistant - goes through `PortalTripService.visibleTrip`,
  which is `DocumentDeliveryQueries.carrierTrip(company, carrier, driver, trip)`; the list is
  `carrierTrips(..., driver, ...)`. A driver gets the same `404` for another driver's trip as for one
  that does not exist.
- **RLS.** `tms.current_driver_id()` reads the setting `tms.driver_id`, which `TenantScopedDataSource`
  writes beside `tms.carrier_id` (always, empty for everyone else). V96 replaces the trip's
  `p_carrier_scope`: for a carrier transaction, `carrier_id = current_carrier_id() AND
  (current_driver_id() IS NULL OR driver_id = current_driver_id())`. Every carrier policy of V57, V70,
  V81, V82, V88 and V93 on a trip's child table already defers to `tms.trip` through an `EXISTS` (which
  is itself filtered), so narrowing the trip narrows all of them - stops, assignments, orders, documents,
  deliveries, evidence, events, incidents, chat, load checks, proposals, positions, COD.
  `push_device` and `ai_usage` stay carrier-wide (a device is the user's; the AI budget is the carrier's).
- `TenantReadCache` keys include the driver.

### 3. Visibility: every committed trip, dispatched or not (D5, amends ADR-018 section 3)

A trip is visible to its carrier (and, for a driver, when it is theirs) once it is **`CONFIRMED`,
`READY_FOR_DISPATCH`, `IN_TRANSIT` or `COMPLETED`** - never `DRAFT` or `CANCELLED` - **regardless of any
warehouse dispatch**. `DocumentDeliveryQueries.VISIBLE_TRIP` is that one definition.

- The list carries `phase`: `UPCOMING` («Próximos»: confirmed or ready, not yet dispatched), `ON_ROAD`
  («En ruta») and `FINISHED` («Finalizados»), and `plannedDepartureAt`. Upcoming trips planned within the
  `days` window are listed first, then departures newest first.
- `dispatchedAt` = the warehouse dispatch time, else `trip.actual_departure_at` (office, override or
  driver). The office document monitor uses the same rule for its date filter and order.
- An upcoming trip's detail is read-only for stops (every execution write still requires `IN_TRANSIT`,
  unchanged); its documents, chat and load check are available. The load check may now be submitted on a
  `CONFIRMED` / `READY_FOR_DISPATCH` trip too - at the dock - because a `REQUIRED` check gates the start.
- **Document tracking** rows are materialised when the trip becomes or stays visible
  (`SHIPMENT_CONFIRMED`, `SHIPMENT_DISPATCHED`, `SHIPMENT_CHANGED`), not only on a warehouse dispatch;
  the warehouse path still materialises too (idempotent). V96 backfills live trips (`CONFIRMED`,
  `READY_FOR_DISPATCH`, `IN_TRANSIT`) that had none; `COMPLETED` history is not backfilled, so the office
  monitor does not fill with closed trips.
- `/shipment-tracking` (ADR-019) is unchanged: it reports what a warehouse dispatched.

### 4. The driver starts the trip (D5, amends ADR-013)

`POST /api/v1/portal/trips/{tripId}/start` `{startedAt?, latitude?, longitude?, odometerKm?}`, header
`Idempotency-Key` (receipt in `tms.portal_action_receipt`, action `TRIP_START`), permission
`portal.stop:execute` (starting is executing my trip, as sharing a position is - ADR-033).

- **Allowed** only when the company's dispatch mode is `MANUAL` or `HYBRID`, the new
  `company_settings.driver_can_start_trip` (default `true`, «Configuración › App del conductor») is on,
  the trip is `CONFIRMED` or `READY_FOR_DISPATCH` with a vehicle and a driver, and - when the load check
  is `REQUIRED` - the check exists. `TripStartPolicy` is the one place these are decided; the portal
  detail carries the result as `start {allowed, blockers[], dispatchMode, loadCheckMode}` so the button
  can say why it is disabled.
- **Refusals:** `EXTERNAL_REQUIRED` -> `409 dispatch-requires-external-confirmation` (the office's code);
  setting off -> `409 driver-start-disabled` (new); no vehicle / no driver / load check missing / any of
  the office's dispatch checks -> `409 conflict`.
- **The office's dispatch, not a second one.** `TripExecutionService.startByDriver` takes the same steps
  as `dispatch` and `applyWarehouseDispatch`: from `CONFIRMED` the ready step then the dispatch (two legal
  transitions; `CONFIRMED -> IN_TRANSIT` stays illegal); `SHIPMENT_READY` and `SHIPMENT_DISPATCHED` to the
  outbox, the webhooks (the warehouse/ERP hears it), the audit and the timeline; the departure alerts and
  with them the customer's «despachado» notice (ADR-032); an open tender withdrawn; the orders to
  execution; the live map shows the trip because it is `IN_TRANSIT` (ADR-033). The timeline entry's
  source is `CARRIER_PORTAL` (V70's rule for a carrier-scoped person).
- **`DispatchSource.DRIVER`** (V96 extends `ck_trip_dispatch_source` and `ck_trip_dispatch_actor`): a
  person, so `dispatched_by` (and `ready_by`) is the driver's app user, never a credential.
  `trip.start_odometer_km` keeps the odometer typed (numeric(10,1), nullable); position and odometer
  also go on the timeline and audit detail. A position informs and decides nothing (ADR-007).
- **The office's dispatch checks are read from the office's view.** `DispatchReadiness` reads the fleet's
  compliance file, which a carrier session never sees (V72), and other drivers' trips, which a driver
  session no longer sees: run in the driver's transaction it would pass checks it cannot read. It is
  therefore evaluated in a read-only `REQUIRES_NEW` transaction under `SystemJobAuthentication` with
  `CompanyScope.withoutCarrier()` (company only, no permission) - the pattern `JdbcAiUsageLedger` already
  uses. Nothing is written there; every write stays in the driver's transaction under the driver's RLS.
- **Clock.** `startedAt` is the phone's tap time, kept through the offline queue; null is now; more
  than five minutes ahead of the server is `400` (the office's rule); before the trip was confirmed /
  made ready is `400`.
- **First dispatch wins.** A start for a trip already `IN_TRANSIT` or `COMPLETED` (the warehouse's
  confirmation came first in `HYBRID`, or the office dispatched) answers `200` with the current trip and
  keeps the receipt, so a queued start settles instead of failing. A warehouse/ERP confirmation that
  arrives after the driver's start is reconciled exactly like ADR-013's second arrival: the trip's
  departure is kept, the document is stored and compared, it never dispatches twice.
- **An ERP may confirm the dispatch.** `POST /integration/v1/dispatch-confirmations` already accepts any
  integration credential holding `integration.dispatch:write`; nothing in it is warehouse-specific
  (`sourceSystem` names the producer). Documented in `WAREHOUSE_EXECUTION_V1.md` §4.4.

### 5. Push (amends ADR-039 sections 7 and 9)

- **When.** `CarrierTripAnnouncer`, called by `ShipmentEventPublisher` - the one place every
  confirmation, dispatch (office, override, warehouse/ERP, driver) and plan change passes - fires
  `DriverPushTrigger.tripVisibleToCarrier` on `SHIPMENT_CONFIRMED`, `SHIPMENT_DISPATCHED` and
  `SHIPMENT_CHANGED`. The type stays `TRIP_DISPATCHED` («Nuevo viaje») for the app's sake; its dedupe
  key is now per trip, carrier **and assigned driver**, so the confirmation rings, the dispatch that
  follows does not ring again, and a newly assigned driver is told.
- **Who.** `DriverPushOutbox.liveDevices` targets, at send time, the devices of the carrier's operators
  (memberships with no driver) and of the login linked to the trip's current driver - never another
  driver of the carrier.
- **A driver's own start** publishes the same facts, so V96 lets a carrier session **insert** a
  `driver_push` row for one of its own visible trips (`p_carrier_scope_insert`). Because
  `INSERT ... ON CONFLICT DO NOTHING` applies the SELECT policy to the proposed row, the carrier session
  may also **read** its own carrier's rows of the trips it can see (`p_carrier_scope_select`; a driver,
  only its own trips' - nothing beyond a shipment number and a Spanish sentence). It never updates or
  retries one (`p_carrier_scope_update`).

### 6. Offline (ADR-019)

«Iniciar viaje» is an `EXECUTION` entry of the portal outbox, in the trip's lane, so it replays before
that trip's arrivals and deliveries (and after a queued load check). Upcoming trips' detail and load
check are cached when the list is read online, so a «Próximo» trip opens without signal.

## Consequences

- Migration V96: membership link and role level, `CARRIER_DRIVER`, `current_driver_id()` and the
  narrowed trip policy, `driver_can_start_trip`, `start_odometer_km`, `DRIVER` source, `TRIP_START`
  action, the `driver_push` insert policy and the document backfill. Catalogue CHECKs are extended from
  their current definition (V82's technique), so a sibling migration's values survive.
- A company with no warehouse runs the whole trip from the phone: the office confirms, the driver sees
  it, checks the load, starts it, delivers it.
- `ExternalDispatchService` still materialises and pushes on a warehouse dispatch; both are idempotent.
- `CarrierDocumentDeliveryIntegrationTest`'s ADR-018 assumption "no warehouse dispatch, nothing visible"
  is reversed by design.

## Alternatives rejected

- **A role-name check (`r.code = 'CARRIER_DRIVER'`) in the identity query.** Services check permissions,
  never role names; a scope level keeps the pairing a property of the catalogue.
- **Running `DispatchReadiness` in the driver's transaction.** It would read an empty compliance file
  and an incomplete calendar and pass a truck the office would stop.
- **Elevating the whole start out of the driver's RLS.** Only the read-only check needs the office's
  view; the writes stay bounded by the driver policy, so a defect in them cannot reach another trip.
- **A new push type `TRIP_ASSIGNED`.** The Android app is being built against `TRIP_DISPATCHED`; its
  meaning ("a trip reached you, open it") is unchanged.
