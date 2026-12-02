# ADR-037 - Same-day replanning: re-optimising a trip on the road, and urgent orders

**Status:** Accepted
**Amended by:** ADR-045 (2026-12-02) - the trip's driver, a person, may reorder the pending stops of a trip on the road (FREE / APPROVAL / DISABLED per company), through the same en-route write path.
**Date:** 2026-11-30
**Migration:** none
**Amends:** ADR-034 section 5 ("apply is legal only before the vehicle leaves"; "live re-optimisation of
trips in execution" listed as not done); ADR-013 section 9 ("orders of a confirmed trip cannot change")
**Constrained by:** ADR-007 / ADR-033 (a position informs a person and never moves a lifecycle), ADR-009
(order execution lifecycle), ADR-010 (routing port), ADR-011 (stop ETA), ADR-013 (warehouse contract),
ADR-014 (release), ADR-018 / V70 / V82 (carrier portal, trip chat), ADR-022 (load geometry), ADR-032
(customer notifications), ADR-005 (tenant RLS)

## Context

ADR-034 gave TMS a route optimiser and ADR-033 a live fleet map, but both stop at the dispatch: a
sequence may be optimised only before the truck leaves, and the map only watches. The prospect
migrating from Drivin (driv.in) runs its afternoons on two things that need both together:

1. **"The route changed since this morning"** - a customer closed early, a stop was failed, traffic.
   The dispatcher wants the remaining stops of a truck that is already out re-sequenced from where it
   is now, not from the depot at 07:00.
2. **"An urgent order just came in"** - which of today's trucks can still take it, at what cost, and
   how far is each truck right now.

Every input already exists and is owned: positions (V29/V81), the stop execution states (V27), the
optimiser port (ADR-034), the routing port with its geodesic quick estimate (ADR-010/ADR-033), the
ETA engine (ADR-011), capacity with geometry (ADR-022), the trip chat (V82) and the ETA-moved
customer notice (ADR-032). This ADR adds no table, no column and no permission.

## Decision

### 1. Re-optimising a trip on the road

`POST /api/v1/planning/trips/{id}/en-route-optimization` (`planning.trip:read`, writes nothing) and
`.../en-route-optimization/apply` (`planning.trip:manage`).

* **What moves.** Only `PENDING` stops. A stop that is `ARRIVED` / `IN_SERVICE` (the truck is there)
  or resolved (`COMPLETED`, `SKIPPED`, `FAILED`) keeps its place at the front of the sequence, in the
  order it has.
* **Where the truck starts** (`VehicleStart`, in order): the stop it is at, leaving once that stop's
  service time has passed since the arrival; its last position if younger than
  `tms.planning.dynamic.position-max-age` (30 min); the last stop it resolved; the origin. Legs from a
  reported position use `RoutingPort.quickEstimate` - the local geodesic, never cached and never sent to
  a vendor, exactly as ADR-033 section 4 - so the provenance says `ESTIMATE`. Legs between fixed places
  come from `RoutingPort.matrix` as in ADR-034.
* **How.** The same `RouteSequenceOptimizer` (jsprit), the truck's start as the depot and its earliest
  start "now"; windows and service times as in ADR-034 (hard first, then relaxed). **Never worse than
  what is there**: the proposal is the optimiser's order only if it misses fewer windows, or as many
  with fewer kilometres.
* **The answer** is ADR-034's `SequenceOptimizationView` (pending stops only, numbered with the
  sequence they will have, origin = the truck's start, departure = when it can drive on) wrapped with
  the start, the fixed stops and the windows at risk before/after, so the office screen reuses the same
  comparison and `RouteComparisonMap`.
* **Apply** takes the pending destinations in the new order and the trip version. Refused with 409
  when the trip is not `IN_TRANSIT`, when the version is stale, or when the set of pending stops
  changed since the proposal (the driver reached or closed a stop meanwhile). It writes the order
  (V78 columns, `sequence_source` `OPTIMIZED`/`MANUAL`), re-stamps the pending stops' ETAs from the
  truck's start (not from the planned departure, which is hours behind), audits `TRIP`/`UPDATE` with
  `change=STOP_SEQUENCE`, `phase=EN_ROUTE`, start source, provenance and km/windows before and after.

**A person decides; a position never does.** The position only says where measuring starts. Nothing
runs by itself: no job, listener or position resequences a trip, and automatic arrival detection stays
deferred (ADR-011). ADR-007's rule is untouched.

### 2. Who is told when a trip on the road changes

* **The driver** - a message in the trip chat (V82 `tms.trip_message`), written on the `OFFICE` side
  as the person who applied it, with the new order and estimated arrivals; idempotent by a key derived
  from the trip and its new version. No "system" flag and no migration: the author is a real person,
  which is the truth. The portal's trip read (`GET /portal/trips/{id}`) gains an additive
  `routeChange` (`changedAt`, `source`, km before/after) whenever `sequence_changed_at` is after the
  departure; the portal shows «La oficina reordenó tus paradas» until the driver acknowledges it (kept
  per trip and change on the phone). The stops already come in the new order - the portal sorts by
  `sequence`, as it always has.
* **Customers** of the stops whose ETA moved - through `CustomerNoticeTrigger.etaRecomputed`, the
  ETA-moved trigger of ADR-032, with the re-stamped schedule. Whether a notice goes out (threshold,
  quiet hours, channel) stays the notification module's decision.
* **The warehouse is not told.** The contract defines `TRANSPORT_PLAN_UPDATED` for a plan before
  departure, and the WMS ignores every plan event once its load is `SHIPPED` (WAREHOUSE_EXECUTION_V1
  §3.3 table). An event it is told to drop is noise. This is deliberate and is the one place this ADR
  answers "only if the contract allows it": it does not.

### 3. Urgent order («Pedido urgente»)

`POST /api/v1/planning/orders/{orderId}/insertion-options` (`planning.trip:read` and
`orders.order:read`, writes nothing) and `.../insertion-options/apply` (`planning.trip:manage`).

**The order.** Released (`READY_FOR_PLANNING`, ADR-014), service date today in the company's zone,
not fully allocated. Otherwise the answer is `eligible=false` with `NOT_RELEASED` / `NOT_TODAY` /
`ALREADY_PLANNED`.

**What the order model allows, stated explicitly.** TMS orders have **no type**: every order is goods
leaving its origin (a warehouse) for its destination. There is no pickup/collection order and no
"already carried" flag in the model, and this ADR does not invent either. Consequently:

| Trip today, same origin | May take the urgent order? | Conditions |
|---|---|---|
| `DRAFT` (run open) | yes, any position | the ordinary assignment rules |
| `CONFIRMED` | **yes, any position** (amends ADR-013 §9) | capacity against the **frozen snapshot**; `SHIPMENT_CHANGED` / `TRANSPORT_PLAN_UPDATED` with `change=ORDER_ADDED` |
| `READY_FOR_DISPATCH` | **no** (`TRUCK_LOADED`) | the load is closed and documented; reopening it at the dock has no contract. Wait until it is on the road with the goods aboard, or cancel and replan |
| `IN_TRANSIT` | **only when the office states the goods are already on the vehicle** (`goodsOnBoard=true`) | the truck left the origin, so the goods are on it only if somebody put them there (spare stock, a load moved from another truck). Without the statement: 409 `GOODS_NOT_ON_BOARD`. Only after the stops already reached; a destination already reached is refused |
| `COMPLETED`, `CANCELLED` | no | |

The statement is a person's, is required on every on-road insertion, and is recorded in the audit
(`goodsOnBoard: true`). If a pickup order type is introduced later, it is the place to relax the
on-road rule - not a flag on this endpoint.

**Ranking.** Today's trips from the order's origin are short-listed by straight-line distance from
anything they touch (stops, the truck's last position) to the order's destination, and the closest
`tms.planning.dynamic.max-candidate-trips` (12, at most 50) are measured. For each: the cheapest
feasible insertion - every position the order may take (after the reached stops on the road), the
whole remaining route re-scheduled from the truck's start with the ADR-011 engine; best is the fewest
windows missed, then the fewest km, then the fewest minutes. Capacity is ADR-022's: the live vehicle
on a draft, the snapshot on a committed trip, each re-stacked for the vehicle's height, plus the unit
height check. Options are ranked: feasible first, then windows newly at risk, added km, added minutes,
most capacity left, closest truck now. Each carries `+km`, `+min`, the new ETA, windows at risk before
and after, the binding capacity dimension and its use, the truck's distance and start, provenance, and
the before/after plans for the map. A blocked trip is still listed, with its reason (`CAPACITY`,
`UNIT_TOO_TALL`, `TRUCK_LOADED`, `DESTINATION_ALREADY_SERVED`, `RUN_CLOSED`).

**Apply** goes through `TripService.insertUrgentOrder`, i.e. the assignment path: version check,
`UrgentInsertionPolicy`, the run's origin and date, not already on a trip, unit height, capacity, the
allocation ledger (row lock), the assignment row, the stop list; then the stop is placed at the chosen
position (never before a reached stop), V78 records the change, and `ASSIGN_ORDER` is audited with
`urgent`, the trip status, the position, `goodsOnBoard` and the km added. On the road the order goes
straight to `IN_EXECUTION` (ADR-009: its trip-mates did at departure), the pending stops' ETAs are
re-stamped from the truck, customers whose ETA moved hear it, and the driver reads in the chat where
the urgent stop is (and sees the portal banner). Before departure the ETAs are recomputed as ADR-011
does when the trip has a planned departure. No permission is added: assigning is
`planning.trip:manage`, as it was.

### 4. Amendments, precisely

* **ADR-034 §5** - "apply is legal only before the vehicle leaves" now reads: the whole-trip resequence
  is legal only before the vehicle leaves; on the road, only the pending stops may be resequenced, by a
  person, through this ADR's endpoint. "Live re-optimisation of trips in execution" leaves ADR-034's
  not-done list. Automatic arrival detection does not.
* **ADR-013 §9** - "orders and vehicle of a confirmed trip cannot change" now reads: the vehicle of a
  confirmed trip cannot change, and orders never leave one; one urgent order may join a `CONFIRMED`
  trip (announced `ORDER_ADDED`), or an `IN_TRANSIT` trip with the goods stated on board (not announced).
  The warehouse contract §3.1 is updated accordingly. A WMS already `LOADING` updates only the
  transport block, so the extra order is not loaded and appears as a discrepancy when the dispatch is
  reconciled (ADR-013 §5) - the existing safety net, by design.

### 5. Observability

`tms.planning.en_route.optimizations{outcome}` (`proposed_improved`, `proposed_unchanged`, `applied`,
`conflict`) and `tms.planning.urgent_insertions{outcome}` (`evaluated`, `no_option`, `not_eligible`,
`applied_draft`, `applied_confirmed`, `applied_on_road`), in `docs/operations/OBSERVABILITY.md`.

## Consequences

* The dispatcher can do in TMS what Drivin sells as dynamic routing, with a person applying every
  change and every figure carrying its provenance.
* **Cost.** A proposal is one optimiser run bounded by `tms.planning.optimization.*` (ADR-034) over a
  trip's pending stops. An options request is at most 12 per-trip matrices (each N x N over a trip's
  places, cached per company) plus O(stops²) schedule evaluations per trip; legs from a moving truck are
  geodesic and cost nothing.
* **Tenancy.** Every read is company-scoped in the repositories and under ADR-005's RLS; the chat
  message and the stops are written in the trip's company; the portal keeps its carrier-scope policies
  (V57/V70/V82). Another tenant gets 404 for the trip and the order.
* **Concurrency.** Both applies compare the trip version first and run under the trip's row lock; the
  ledger's order lock refuses a double insertion of the same order; an on-road apply also refuses a
  proposal whose pending set no longer matches.
* **Known edges, accepted.** A POD for an order added on the road reaches the WMS for an order it did
  not load (v1.1 §7.2). A carrier tender already accepted is not re-sent for the extra order. Whether
  document delivery tracking (ADR-018) creates rows for an order added after dispatch was not verified
  by this change. Positions older than 30 minutes are not used; the truck is placed at its last
  resolved stop instead, and the screen says so.
* **Not done.** Automatic re-optimisation (no job, no trigger), moving orders between two trips on the
  road, splitting an urgent order, a pickup order type, and reopening a loaded truck.
