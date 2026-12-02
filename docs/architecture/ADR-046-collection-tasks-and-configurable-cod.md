# ADR-046 - Collection tasks and configurable cash on delivery

- Status: accepted
- Date: 2026-12-02
- Migration: V98 (`V98__collection_tasks_and_configurable_cod.sql`)
- Requirement: owner decision D2 (`docs/roadmap/2026-12-PLAN_PLANIFICACION_COBRANZA_TRANSPORTISTA.md` §6b), plan
  item 2.3 («Mi caja»), and the cash-on-delivery defects E11-E16 of the same plan (§2).
- Amends: ADR-041 (collection rules, the hand-over, the report). Related: ADR-043 (redelivery carries the unpaid
  balance), ADR-044 (driver identity and the office-view read technique), ADR-018/V70 (portal actions,
  `Idempotency-Key`), ADR-023 (D-01, four eyes).

## Context

ADR-041 records a collection only after the goods were handed over, per order, and hands the driver's cash in
once per trip and currency. The evaluation of December 2026 found that a distributor also (a) takes money when a
delivery fails - the customer refuses the goods but pays what is owed - and (b) sends the driver to collect earlier
invoices at a stop with no delivery at all. It also found defects: a collection after a confirmed hand-over could
not be handed in (E11); the ceiling read collections under carrier RLS, so another carrier's earlier payment was
invisible and the same order could be collected twice (E12); the lock was per trip, not per order (E13); the
terms' currency could change under existing collections and the report counted an order's terms once per trip
(E14); a delivery turned from DELIVERED into FAILED left its payments unmarked (E15); and an ERP re-send that
changed only the `cashOnDelivery` block answered `UNCHANGED` (E16).

## Decision

### 0. D-01 holds

Nothing here moves money. A collection task is a record of a debt the ERP books; its payment is a row of the same
ledger as an order's.

### 1. Two company switches, both off by default

`company_settings.cod_collect_on_failed_delivery` and `cod_collect_without_delivery`, through
`shared.settings.CashOnDeliverySettingsPort` (answered by `iam`), edited at
`GET|PUT /admin/companies/current/cash-on-delivery-settings` (`iam.company:read|manage`), audited on COMPANY.
A refused action because a switch is off answers `409 cod-feature-disabled`.

### 2. Collecting on a failed delivery

With the first switch on, `CodCollectionService` accepts a collection (portal - with the delivery or alone - and
office) when the order's delivery on that trip is `FAILED`; `REJECTED` and `NOT_ATTEMPTED` stay refused. The
ceiling still holds. «Reeditar» (ADR-043) already subtracts everything covered from the terms, so the redelivery
order carries only the unpaid balance - now including what was paid on the failed attempt.

### 3. Collection tasks (`tms.collection_task`, planning module)

Company, destination (the customer's location), customer name, document type (`INVOICE|RECEIPT|DEBIT_NOTE|OTHER`)
and number, amount, currency, accepted methods (never `CREDIT`), due date (informative), `collect_from`, notes,
source `OFFICE|INTEGRATION` with the V31 actor rule, external source + reference (unique, the integration upsert
key), the assigned trip and stop with how (`AUTO|OFFICE`) and when, version.

- **Status is derived.** The row stores `OPEN` or `CANCELLED`; `PARTIAL` and `COLLECTED` come from the ledger.
  Storing them would need the driver's session - carrier RLS, which writes none of the shipper's rows - to update
  the task, or a second write transaction that would deadlock on the row the payment locked. Deviation from the
  brief's "status OPEN|PARTIAL|COLLECTED|CANCELLED" column, by design: the API returns the four values.
- **Payments** are `tms.cod_collection` rows with `collection_task_id` set and `order_id` null (exactly one, a
  CHECK): reports, corrections, vouchers and the cash hand-over keep one ledger. Office:
  `POST /cash-on-delivery/trips/{t}/collection-tasks/{task}/collections|adjustments`. Portal:
  `POST /portal/trips/{t}/stops/{s}/collection-tasks/{task}/collections` - the V70 shape (trip `IN_TRANSIT`,
  carrier/driver boundary, `Idempotency-Key`, new portal action `COD_TASK_COLLECT` whose receipt names the task in
  a new `collection_task_id` column), only at the task's stop, only once that stop was reached.
- **Office CRUD** `GET|POST /collection-tasks`, `GET|PUT /collection-tasks/{id}`, `POST .../cancel` (reason;
  refused once something was collected), `GET .../trip-candidates`, `PUT|DELETE .../assignment`. Read
  `settlement.invoice:read`, write `settlement.payment:record` (no new permission). The currency is fixed once
  collected; the amount never drops below what was collected.
- **ERP** `POST /integration/v1/collection-tasks`, scope `integration.collection-task:write` (FINANCE), operation
  `collection-task.upsert`, through `shared.reference.CollectionTaskIntakePort`: `CREATED` 201, `UPDATED`,
  `UNCHANGED`; `cancelled: true` withdraws it. Contract: `INBOUND_API_V1.md` §16.
- **Assignment.** Automatically to the earliest unfinished trip (`DRAFT`, `CONFIRMED`, `READY_FOR_DISPATCH`,
  `IN_TRANSIT`) with a stop at the destination planned on or after `collect_from`: when the task is created or
  edited, and when a trip is confirmed (`PlanningRunService.confirmTrip`). A task left on a finished or cancelled
  trip without being collected in full is free to move to the next one. By hand («Asignar al viaje») to any
  unfinished trip with such a stop. Audited `COLLECTION_TASK_ASSIGNED|UNASSIGNED`; creation, edit and cancel are
  `CREATE|UPDATE|CANCEL` on the new aggregate `COLLECTION_TASK`.
- **RLS.** Tenant policy; restrictive carrier policy deferring to `tms.trip` (so V96 narrows it to a driver's
  trips); a carrier session writes none, but may `SELECT ... FOR UPDATE` its trip's task (USING only). No DELETE.

### 4. The ceiling, read as the office sees it, serialised per order (E12, E13)

`CodOwnerLedger` sums what was covered on the caller's trip in the caller's own transaction, and on every other
trip in a read-only `REQUIRES_NEW` transaction run as a machine context with the company and no carrier, driver or
permission (`CompanyScope.withoutCarrier`, the technique ADR-044 uses for a driver's dispatch readiness). Before
reading, the order's terms row (`CashOnDeliveryLookupPort.lockTerms`, `SELECT ... FOR UPDATE` in orders) or the
task's row is locked, so a second payment of the same subject - on another trip, by another carrier - waits and
then sees the first. The portal's `remaining` uses the same read.

### 5. Supplementary hand-overs (E11)

`cod_handover.supplement_number` (0 = first count). With a confirmed count already there, recording a hand-over
counts what was collected after it: expected = cash and cheques now − the expected of the confirmed counts;
refused when that is not positive. Four eyes as before; at most one PENDING per trip and currency
(`uq_cod_handover_pending`), one live per supplement (`uq_cod_handover_live` redefined). The trip detail lists every
confirmed count and `uncounted`.

### 6. Report semantics (E14, E15)

- The terms' currency cannot change once anything was collected (`409`).
- **Each order is due once.** On the order's latest trip, once handed over, its remaining balance is due - the
  terms less what was covered on its other trips and less what a live redelivery order carried away; on every other
  trip (an earlier attempt, a failed one) what was taken there is what was due there. A single-trip order is due its
  terms, as in V93. A task never produces a "difference": its open balance is pending on its trip.
- **Flagged collections** are derived, not stored (the ledger is append-only): an order's payment whose delivery on
  that trip is no longer `DELIVERED`/`PARTIAL`, unless it is `FAILED` and the first switch is on. Shown per payment,
  per order and per trip («Cobro observado»), counted in the totals and the export.

### 7. ERP re-send of the terms only (E16)

`CashOnDeliveryService.apply` reports whether the terms changed; the order upsert then answers `UPDATED` while the
order keeps its version.

### 8. «Mi caja» (plan item 2.3)

`GET /portal/cash-summary?date=` (`portal.trip:read`): per currency and method, per trip and stop (orders with terms
and tasks), still to collect, and the hand-over status (`NOT_COUNTED|PENDING|CONFIRMED`). A driver sees its own
trips, an operator the carrier's. Trips of that operating day or departed that day. Read-only.

## Consequences

- A company can collect on failed deliveries and collect earlier debts at a stop, with the same offline-safe
  capture, ledger, report and four-eyes hand-over as cash on delivery.
- A portal payment opens a second, short read-only transaction (one more pooled connection for a few
  milliseconds). The office's own actions read in their own transaction.
- **Migration numbering.** V97 belongs to another package written in parallel; in this branch V97 is missing and
  `MigrationConventionTest.versionsAreUniqueAndContiguous` fails until both merge. V98 restates the audit vocabulary
  and the integration scope list whole (the repository's convention); if V97 restates either, V98's must become the
  union.

## Not done (named)

A per-stop collection with several methods split across orders (plan 2.1), per-method rules (2.2), a daily cash
closing across trips (2.4), alerts and webhooks of collections (2.5), a task's own permission (D2 kept the existing
finance permissions), tasks in the Excel order import and the commerce/ERP order connectors, auto-assignment when a
stop is added to an already confirmed trip (the office assigns by hand).
