# ADR-043 - Rescheduling an order, and a redelivery order for a failed one

**Status:** Accepted - 2026-12-02 (business decision approved by the owner)
**Migration:** V95 (`V95__order_reschedule_and_redelivery.sql`)
**Amends:** ADR-009 (reopen), ADR-013 §9 (orders leaving a confirmed trip), ADR-014 (the service date
after release)

## Context

Orders can be moved freely while no trip exists. After that, two everyday situations had no good answer:

1. **The day changes before the truck leaves.** The customer asks for Thursday, there is no stock, the
   road is closed. Changing `service_date` was an *edit*, which resets the order to `NOT_READY`, is refused
   while any share is on a trip (R3, `SPLIT_ORDER_EXECUTION.md`), and a confirmed trip could only lose an
   order by being cancelled whole (ADR-013 §9). Planners cancelled and replanned whole shipments to move one
   order.
2. **A delivery failed or fell short.** `OrderService.reopenForPlanning` (ADR-009) puts the *same* order
   back to `READY_FOR_PLANNING`. But its `service_date` stays in the past, so no run takes it (runs take
   orders whose service date equals the run date); a partial is replanned in full (L1); the same document
   number is dispatched twice although the warehouse, the ERP and the remission guide already closed it;
   attempts mix in one order; and cash on delivery carries the full terms again.

## Decision

### 1. «Reprogramar»: a new date, and off a trip that has not left

`POST /api/v1/orders/{id}/reschedule` `{serviceDate, reasonCode, note}`; bulk `POST /api/v1/orders/reschedule`
`{orderIds[1..200], serviceDate, reasonCode, note}` answers 200 or 207 with one result per order
(`RESCHEDULED` / `REFUSED` + message), each order in its own transaction (the bulk release pattern).

- **Which orders.** `NOT_READY`, `READY_FOR_PLANNING`, `PLANNED`. `IN_EXECUTION` is refused ("already on the
  road: record the delivery result instead"); a closed-out shortfall points to «Reabrir»/«Reeditar»;
  `DELIVERED` and `CANCELLED` are refused. `NOT_READY` is accepted (it stays `NOT_READY`) so a bulk action on
  the scheduling board, which shows both, works on its whole selection.
- **The date.** Today or later in the company's time zone, and different from the current one.
- **The reason.** A closed catalogue (Java enum `RescheduleReason` + CHECK): `CUSTOMER_REQUEST`,
  `CUSTOMER_ABSENT`, `NO_STOCK`, `ADDRESS_ISSUE`, `NO_CAPACITY`, `CREDIT_HOLD`, `WEATHER_OR_ROAD`, `OTHER`
  (`OTHER` needs a note, <= 500 characters).
- **Off the trip.** If a share is on a trip in `DRAFT`, `CONFIRMED` or `READY_FOR_DISPATCH` with **no**
  `tms.external_dispatch` row, planning takes it off through the new port
  `shared.reference.OrderTripReleasePort` (implemented by `planning.application.OrderTripReleaseService`;
  `orders` imports nothing of planning). Per trip, in trip-id order: the trip row is locked with a version
  bump (`findByIdAndCompanyIdForAssignment`), the assignment is closed and its allocation released (split
  shares included - each released exactly), the stop goes when nothing else is delivered there and the rest
  keep their sequence, the ETAs of the stops from the removed position on are cleared (a stale estimate looks
  current; «Recalcular ETA» recomputes), the trip is audited `REMOVE_ORDER` and - when the plan was confirmed
  (`confirmedAt`) - `SHIPMENT_CHANGED` with `change=ORDER_REMOVED` is published (contract
  `TRANSPORT_PLAN_UPDATED`).
- **Refusals (409, nothing changed).** A share on an `IN_TRANSIT` trip or on a trip with a warehouse
  dispatch; part of the order still allocated after the undispatched shares came off (a departed share).
  **And the last order of a committed trip**: an empty confirmed shipment is not a plan and the warehouse
  would be handed an empty load; cancelling the trip is the existing, announced way out (it returns the order
  to the pool), and the reschedule follows.
- **Permissions.** The endpoint needs `orders.order:manage`; taking the order off a trip additionally needs
  `planning.trip:manage` (the permission that governs removing an order from a trip), checked by planning.
  No new permission.
- **Not a content edit.** The order keeps `NOT_READY`/`READY_FOR_PLANNING`; a `PLANNED` order whose trip it
  came off returns to `READY_FOR_PLANNING` (`TransportOrder.reschedule`). It is not reset to `NOT_READY`,
  because nothing a release judged changed but the day. Runs take orders whose `service_date` equals the run
  date (`PlanningRunService`), which is what makes the new date effective (ADR-014 §2).
- **History.** `tms.order_reschedule` (company, order composite FK, from/to date, reason, note,
  `released_trip_id` + shipment number snapshot, `created_at`, `created_by` XOR `created_by_client` - the V31
  rule), append-only (no UPDATE/DELETE grant), tenant policy (ADR-005) and a restrictive policy that hides it
  from carrier sessions. Audit `ORDER_RESCHEDULED`.
- **No new status.** «Reprogramado (n)» is derived: `attempts.rescheduleCount` and `attempts.lastReschedule`
  on order list/detail rows and scheduling board rows (three batched queries per page), filter
  `rescheduled=true` on `GET /orders/scheduling`, and `GET /orders/{id}/reschedules`.

### 2. «Reeditar»: a redelivery order

`POST /api/v1/orders/{id}/redelivery` `{serviceDate, reasonCode, note, originId?}` -> 201 with the new
order; `GET /orders/{id}/redelivery-preview` shows what it would create.

- **From** `DELIVERY_FAILED` or `PARTIALLY_DELIVERED` only, and not while the order has a non-cancelled
  redelivery (`uq_transport_order_open_redelivery`, partial unique index on `redelivery_of_order_id` where
  `status <> 'CANCELLED'`). The original's row is locked, so two «Reeditar» serialise.
- **Number** `<rootNumber>-R<n>`: the chain is rooted at the first order (`root_order_id`) and `n` is the
  highest attempt of the chain plus one (cancelled attempts count, so a number is never reused): a redelivery
  of `PV-100-R1` is `PV-100-R2`. Columns `redelivery_of_order_id`, `root_order_id`, `redelivery_attempt`,
  `redelivery_reason_code`, `redelivery_note` (all-or-nothing CHECK, composite self-FKs).
- **Copied:** customer, destination (must still be active), notice contact and opt-out (through
  `OrderNotificationContactPort.copyContact`), windows, priority, order type, customer reference; origin =
  `originId` or the original's. The ERP key (`external_source`/`external_reference`) is **not** copied - it is
  unique and belongs to the original document; the partner reaches it through the redelivery block (§4).
- **Lines = what is still owed:** per line, ordered minus delivered summed over every delivery of the order
  (V75 `tms.order_delivery_line`, through the new `OrderFulfillmentPort.deliveredByLine`). Nothing handed
  over -> the whole order. **Something handed over without saying which products** (a partial recorded in
  kilos only, or an outcome-only record) -> 409: record the per-product quantities first. An order without
  lines: a failure copies its declared totals; a partial is refused.
- **Physical figures** go through the order-creation code: `OrderLinePhysicalResolver` (each line keeps the
  block, source and profile version of the original line, ADR-022 copy rule 2) and `TransportOrder.applyLines`
  (totals, geometry). Pallets of a line are prorated to the pending quantity. A declared total is carried only
  for a measure no pending line carries, prorated by the pending share of the ordered quantity.
- **Cash on delivery:** child terms = original terms minus the net covered so far (money and credit,
  corrections, every trip - `CodCollectionService.coveredFor`, exposed as `CashCollectionLookupPort.coveredFor`,
  read in the office's owner scope); none when that is <= 0; same currency and methods.
- **Status:** created `READY_FOR_PLANNING` with the new date (the original was released; audited
  `ORDER_RELEASED` with its eligibility and `redelivery=true`).
- **The original** keeps its true status; its live child is derived (`attempts.redeliveredBy`). It can no
  longer be reopened, redelivered again or cancelled (cancel the child instead). It is not "pending backlog":
  the only backlog count (`OrderBacklogTotals`) already counts a shortfall as planned demand, and the new work
  is the child, counted as ready to plan.
- **Audit** `ORDER_REDELIVERY_CREATED` on both orders (+ `CREATE` on the child). **Outbound:**
  `ORDER_REDELIVERY_CREATED` in the business outbox and webhook vocabulary (V61's mechanism).

### 3. The redelivery mode

`tms.company_settings.redelivery_mode`: `REOPEN` (default - ADR-009 unchanged) or `REDELIVERY_ORDER`.
Read through `shared.settings.OrderRedeliverySettingsPort` (iam), edited at
`GET|PUT /admin/companies/current/order-redelivery` (`iam.company:read|manage`) and read by the order screens
at `GET /orders/redelivery-mode` (`orders.order:read`). «Reeditar» works in both modes. In `REDELIVERY_ORDER`
mode `reopenForPlanning` is refused (409 pointing to «Reeditar»); in `REOPEN` mode reopen works unless a
redelivery child exists.

### 4. Outbound

`ORDER_REDELIVERY_CREATED` (`resource.type = "order"`, reference = the **new** order). The webhook envelope
carries no payload (WEBHOOKS_V1), so the original number, its ERP key and the pending lines are in an additive
`redelivery` block of `GET /integration/v1/orders/{orderNumber}` (`WAREHOUSE_EXECUTION_V1.md` §7.4).
`SHIPMENT_CHANGED` gains `change=ORDER_REMOVED` (§1).

## What this amends

- **ADR-009.** Reopen is no longer the only second attempt, and is refused when the order has a live
  redelivery or the company works in `REDELIVERY_ORDER` mode.
- **ADR-013 §9.** "No order ever leaves a confirmed trip except by cancelling it" now has a second
  exception (ADR-037 was the first, for joining): «Reprogramar» may take an order off a `CONFIRMED` or
  `READY_FOR_DISPATCH` trip with no warehouse dispatch, announced as `SHIPMENT_CHANGED`, never its last order.
  The vehicle never changes.
- **ADR-014.** The service date of a released order can change without un-releasing it, through
  «Reprogramar» only, with a reason and a history.

## Consequences

- One table, five columns on `transport_order`, one settings column, two audit actions, one business event.
  No new `OrderStatus`, no new permission, no scheduler.
- A split order (V37) whose shares are all undispatched comes off every trip at once; one with a departed
  share cannot be rescheduled (L1 still holds for it - «Reeditar» after close-out is the way).
- The warehouse learns of an order leaving a loaded truck only through `TRANSPORT_PLAN_UPDATED`; once a
  dispatch arrived the reschedule is refused, which keeps ADR-013's safety net.

## Not done (named)

- Rescheduling by an integration credential (the history models `created_by_client`; no M2M endpoint yet).
- Recomputing the ETAs of the trip an order left: they are cleared, and recomputed on request.
- A per-reason report of reschedules (the data is there: `tms.order_reschedule.reason_code`).
