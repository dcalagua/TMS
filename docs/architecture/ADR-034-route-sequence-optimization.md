# ADR-034 - Route sequence optimisation behind a port, on jsprit

**Status:** Accepted
**Date:** 2026-11-30
**Migration:** V78
**Lifts from "Deferred by decision":** OR-Tools / route optimisation (`CLAUDE.md`)
**Supersedes in part:** ADR-011's closing line "Route optimisation - choosing the sequence rather
than scheduling it - stays deferred"; `PlanningEngine`'s and `PlanningMode`'s "OR-Tools is deferred
by decision" notes
**Amended by:** ADR-037 (section 5: the pending stops of a trip on the road may be re-sequenced by a
person; "live re-optimisation of trips in execution" leaves the not-done list)
**Constrained by:** ADR-010 (routing provider port), ADR-011 (stop ETA), ADR-014 (release and
eligibility), ADR-022 (load geometry), ADR-005 (tenant RLS)

## Context

### The concrete requirement

`CLAUDE.md` deferred route optimisation "until a concrete requirement and an ADR justify it". The
requirement now exists and is commercial, not technical: a prospect is migrating from Drivin
(driv.in), whose core product is exactly this - "the sequence per vehicle in seconds, with time
windows and capacities" - followed by a post-optimisation route editor. A TMS that assigns orders to
trucks (`HEURISTIC_V1`, `PLANNING_V2`) and computes ETAs for a sequence a person typed (ADR-011), but
cannot propose the sequence, loses that evaluation on its headline feature.

### Why the inputs are ready

Everything an optimiser needs is already stored and owned, so this is not a model change:

* per-leg distance and drive time behind `RoutingPort`, cached per company, with provenance
  (ADR-010, V38) - and a real road provider is being added behind the same port, which an optimiser
  inherits for free;
* service time per location (V14) and service windows per stop / requested windows per order (V11);
* capacity in weight, volume, pallets, floor area and height, with effective volume for stackable and
  nestable goods (ADR-022, V62);
* the shift a trip must fit (`PlanningShift`, JOB 05) and the release/eligibility of orders for a day
  (ADR-014), already enforced by `AutoPlanningService` before any engine runs;
* the `PlanningEngine` port, written in JOB 05 "before there is a solver, so a solver can sit beside
  the heuristics without planning being rebuilt around it".

## Decision

### 1. A port, `RouteSequenceOptimizer`

`planning.application.optimization.RouteSequenceOptimizer` takes a `VrpProblem` - an index-based
distance/time matrix, vehicles (capacity vector, earliest start, latest end, skills) and jobs
(location, demand vector, service minutes, optional window, required skills) - and returns a
`VrpSolution` (routes, unassigned jobs, jobs planned late). No TMS type crosses it. The matrix is an
input, resolved from `RoutingPort` by the caller, so the optimiser touches no repository, no network
and no clock beyond its own time ceiling.

### 2. jsprit, not OR-Tools

| | jsprit (`com.graphhopper:jsprit-core:2.0.0`) | Google OR-Tools (Java) |
|---|---|---|
| Runtime | pure Java 21 jar | JNI over a native C++ library per OS/arch |
| Render / containers | nothing to install | platform jars (~40-60 MB), native loading, glibc coupling |
| VRPTW + capacities + skills + open routes | yes, out of the box | yes (routing library) |
| Determinism | seeded `Random`, single thread | deterministic with a fixed strategy |
| Licence | Apache-2.0 (+ trove4j LGPL-2.1, commons-math3 Apache-2.0) | Apache-2.0 |

jsprit is chosen. OR-Tools would be a fine solver, but its native library is a deployment cost on
Render paid by every build for a gain we cannot show at our problem sizes (tens of stops per trip,
hundreds of orders per day). No blocker was found in jsprit: the 2.0.0 release targets Java 21 and
keeps the 1.x API. trove4j is LGPL-2.1 used as an unmodified library, which is compatible with
server-side use; it is recorded here so a licence review finds it. Only
`planning.infrastructure.JspritRouteSequenceOptimizer` imports jsprit; an OR-Tools or vendor
implementation would be one more class behind the port.

### 3. How a problem is solved

* **Objective: kilometres.** One cost unit per km, 0.01 per driving minute as a tie-break, and a
  configurable fixed cost per vehicle opened (default 50 km-equivalents) so a day is not spread over
  every free truck to save a few kilometres. Routes are open - no return leg - matching
  `TripRouteMetrics`.
* **Hard:** capacity, unit height (as nested skills), the shift (`PlanningShift`).
* **Windows: hard first, then relaxed.** A strict pass honours every window; a job with a window
  that no vehicle can meet is solved again without it and comes back as "planned late". This keeps
  JOB 05's rule - *the shift refuses and the window is counted* - instead of leaving a customer
  with nothing. Late jobs are counted in `lateOrders` / `windowViolations`.
* **Bounded and deterministic.** `tms.planning.optimization.*`: `max-iterations` (2000),
  `max-iterations-without-improvement` (300), `time-limit` (10 s), `seed` (4711),
  `vehicle-fixed-cost-km` (50). Single thread, seeded. The iteration bound is what ends a test's
  search, so tests are machine-independent; the time limit is a production ceiling and, when it is
  what stops a large search, the answer may differ between a fast and a slow machine. That trade is
  accepted and stated.

### 4. Single trip: propose, preview, apply

`POST /api/v1/planning/trips/{id}/sequence-optimization` returns the current and the proposed order,
each driven (km, driving minutes, total minutes) and scheduled with `StopScheduleEngine` exactly as
ADR-011 does (ETAs, waits, window violations), the saving, and the provenance: `ROAD` when every leg
came from a router, `ESTIMATE` when any came from the geodesic estimator, `NONE` when nothing could
be measured. Stops without coordinates keep their relative order at the end and are counted.

**Never worse than what is there.** The proposal is the optimiser's order only if it misses fewer
windows, or as many with fewer kilometres; otherwise the current order is returned with
`improved = false`.

`POST .../sequence-optimization/preview` measures any order (the route editor's draft) the same way.
`POST .../sequence-optimization/apply` writes an order with the trip version the planner saw
(optimistic check, 409 on a stale one), records it (V78), recomputes the ETAs when the trip has a
departure, and audits it.

### 5. A human applies; nothing is resequenced silently

Optimisation proposes and a person applies, through `confirmDialog`. Apply is legal only before the
vehicle leaves (`DRAFT`, `CONFIRMED`, `READY_FOR_DISPATCH`); an `IN_TRANSIT` trip is being driven to
the order it has. No job, listener or engine resequences a trip by itself.

**Amends ADR-013 section 9.** That section names the driver as "the one thing about a committed plan
that may still change". The stop order joins it: before the vehicle leaves, a planner may still
resequence a `CONFIRMED` or `READY_FOR_DISPATCH` shipment. Because the published plan carries the
stop sequence (`ShipmentPlanStopV1.sequence`, read live), the change is announced the same way a
driver change is: `SHIPMENT_CHANGED` (`TRANSPORT_PLAN_UPDATED` in the warehouse contract) with
metadata `change=STOP_SEQUENCE`, and only for a shipment that was confirmed - a draft nobody outside
has seen. What the shipment *carries* stays locked; only the visiting order moves.

### 6. Multi-vehicle: `OPTIMIZED_VRP_V1`, a third `PlanningEngine`

The same port, called with the day's eligible orders (ADR-014, unchanged: `AutoPlanningService`
still decides eligibility, calendar and free fleet) and free vehicles. Assignment and sequence are
decided together; capacity uses `PlanningInput.loadOn`, i.e. ADR-022's effective volume and floor
area, with the most demanding re-stacking across the fleet given to the solver and every route
re-checked afterwards against its own vehicle with the exact `CapacityLimits.accommodates` rule - so
nothing it proposes can be refused at apply time for capacity. Orders come out in visiting order, so
`Trip.syncStops` (which appends in assignment order) produces the optimised sequence with no second
write. It is opt-in like `PLANNING_V2`; `HEURISTIC_V1` stays the default until real datasets say
otherwise.

`GET /api/v1/planning/runs/{id}/auto-plan/comparison?engines=...` runs several engines on the same
snapshot and measures every proposal with one ruler (`ProposalMeter`: same matrix, same open-route
km, same service and shift clock), so `HEURISTIC_V1` - which scores nothing itself - gets figures,
and a difference between rows is a difference between plans.

### 7. Persistence (V78)

Four nullable columns on `tms.trip`: `sequence_source` (`OPTIMIZED` | `MANUAL`),
`sequence_changed_at`, `sequence_baseline_km`, `sequence_result_km` - all set together (CHECK). One
fact per trip, overwritten by the next resequencing; the history is the audit trail
(`TRIP` / `UPDATE`, metadata `change=STOP_SEQUENCE`, source, algorithm, provenance, km and window
violations before and after). A new audit action was deliberately not added: every migration that
adds one restates the whole `ck_audit_event_action` list, and parallel migrations would drop each
other's values. `tms.trip` already has its tenant policy (ADR-005) and `tms_app` already holds
UPDATE on it. No permission is added: proposing and previewing need `planning.trip:read`, applying
needs `planning.trip:manage` - the authority of the existing stop reorder.

## Consequences

* The optimiser gets better on its own when a road provider is configured behind `RoutingPort`; the
  UI says which figures are estimates.
* **Matrix size.** The optimiser asks `RoutingPort.matrix` for N x N over the located places, and
  routing answers at most `tms.routing.matrix-limit` legs (default 2500, about 50 places; maximum
  10 000, about 100) - the rest come back unknown rather than failing (ADR-010). A single trip rarely
  has 50 stops; if it does, the unmeasured legs show as unscheduled stops and the provenance still
  says what was measured. A planning day over the limit is planned without distances by
  `AutoPlanningService`'s existing all-or-nothing rule, for every engine alike - so for such days
  raise the limit (with OSRM the whole matrix is one provider table call). Chunking the matrix is a
  follow-up if days that large become normal.
* A tenant's matrix never leaves its company (ADR-010 cache scoping); the solver runs in-process.
* A large day costs at most `time-limit` of CPU per comparison row and per preview; the comparison
  runs every engine, so its worst case is roughly one time limit.
* Deliberately not done: splitting orders across vehicles, multiple depots, driver breaks, pickup and
  delivery pairs, return-to-depot costing, per-vehicle shift starts (the run's shift applies to every
  vehicle; `VrpProblem.Vehicle` already carries its own start for when fleet availability does), and
  live re-optimisation of trips in execution (stays out with automatic arrival detection, ADR-011).
