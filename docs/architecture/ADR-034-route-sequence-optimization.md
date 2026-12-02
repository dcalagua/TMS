# ADR-034 - Route sequence optimisation behind a port, on jsprit

**Status:** Accepted
**Amended by:** ADR-045 (2026-12-02) - the trip's driver, a person, may reorder the pending stops of a trip on the road (FREE / APPROVAL / DISABLED per company), through the same en-route write path.
**Date:** 2026-11-30
**Migration:** V78
**Lifts from "Deferred by decision":** OR-Tools / route optimisation (`CLAUDE.md`)
**Supersedes in part:** ADR-011's closing line "Route optimisation - choosing the sequence rather
than scheduling it - stays deferred"; `PlanningEngine`'s and `PlanningMode`'s "OR-Tools is deferred
by decision" notes
**Amended by:** ADR-037 (section 5: the pending stops of a trip on the road may be re-sequenced by a
person; "live re-optimisation of trips in execution" leaves the not-done list); the scale and multi-depot
addendum at the end (2026-11-30); ADR-040 (fleet simulator) builds on it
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

## Addendum (2026-11-30) - real scale and multi-depot

**Requirement.** A prospect plans 200-500 stops a day (Grupo Valle Norte: two warehouses, Lurín and
Callao). Two things broke at that size, and the second hid the first:

1. **A large day was planned without distances.** `RoutingService.matrix` answered at most
   `tms.routing.matrix-limit` legs (2500, about 50 places) and left the rest absent;
   `AutoPlanningService` correctly refused to believe half a matrix (an absent leg reads as 0 km) and
   planned the whole day on `TravelMatrix.EMPTY` - silently, for every engine. Raising the limit was
   no answer either: the matrix path read and wrote the cache leg by leg through JPA, so a 500-place
   matrix was half a million round trips and a quarter of a million managed entities.
2. **jsprit did not finish.** Its default regret construction re-scores every unassigned job after
   each insertion and is not bounded by the time limit: 800 stops took 81 s before answering.

### Decisions

* **Every leg has a distance.** `matrix-limit` defaults to 250 000 legs (a 500-place day; ceiling
  1 000 000, `AutoPlanningService`'s own 1000-order cap). Legs beyond it are the local geodesic
  estimate - never cached, never sent to a vendor, marked `FALLBACK` and counted
  (`tms.routing.lookups{outcome=over-budget-estimated}`) - instead of absent. `PlanningTravelResolver`
  (shared by auto-plan, the engine comparison and the fleet simulator, ADR-040) fills any leg routing
  still left out with `quickEstimate`; only a leg nobody can even estimate drops the day to no
  distances, as before. The proposal's `distanceEstimated` says what the figures are.
* **A bulk matrix path** above `matrix-bulk-threshold` (2500 legs, so every matrix the product asked
  before keeps its proven leg-by-leg path): with no road provider the matrix is computed in memory and
  touches no table (a cached straight line costs more to read than to recompute); with a provider,
  the cache is read per block of 100 origins in one statement each and written in one batched
  `INSERT ... ON CONFLICT` on `uq_travel_estimate_leg`'s columns (`TravelEstimateBulkStore`, plain
  JDBC, nothing left in the persistence context, a race refreshes instead of aborting the
  transaction), and the provider is asked `matrix-chunk-origins` (100) whole rows at a time, so one
  failing request degrades only its own rows to the estimate. Read-only transactions write nothing,
  as before. Estimates in a bulk matrix share one timestamp and cached `Duration`s: a 640 800-leg
  matrix holds in about 80 MB (153 MB before sharing them).
* **jsprit tuned for size** from 100 jobs: fast regret (incremental insertion scores - the same
  insertions, an order of magnitude faster), spatial filter (a job is tried against nearby routes
  only), and vehicles of the same capacity share one jsprit type. Small problems keep the defaults, so
  every answer proven on them is unchanged.
* **No `THREADS > 1`.** Measured: 300 stops, the same seed and iteration bound, four threads - three
  runs, three different plans (934, 882, 952 km); one thread - three identical plans. A planner who
  presses "plan" twice must get the same answer.
* **Zones instead** (`PartitionedRouteSequenceOptimizer`, the injected `RouteSequenceOptimizer`, a
  decorator in front of jsprit). From `partition-from-jobs` (300) the day is split - by depot first
  (each job to its nearest depot), then into balanced zones of about `jobs-per-partition` (200):
  farthest-first seeds on the matrix, regret-ordered assignment with a 15 % balance cap, three
  medoid refinements. The fleet is shared by need (the larger of a zone's share of stops and of
  demand in the scarcest dimension; largest remainder; at least one truck each; handed out in fleet
  order so every zone gets a mix of sizes). Zones are solved in parallel on a fixed pool
  (`parallelism`, default min(4, processors)), each single-threaded and seeded - deterministic as a
  whole - and whatever a zone could not place is retried on the trucks no zone used. The cost is
  the zone boundary; the benchmark below shows it is smaller than what the extra search buys.
* **The ceiling scales with the day:** `time-limit` (10 s) for up to 100 jobs, plus
  `time-limit-per-hundred-jobs` (2 s) per extra hundred, at most `max-time-limit` (30 s). With zones
  the ceiling applies to each zone, concurrently.
* **Multi-depot.** `VrpProblem.Vehicle.startIndex` (null = the problem's depot) and
  `PlanningInput.vehicleOrigins` (vehicle -> depot; empty for every real planning run, which has one
  origin). `OPTIMIZED_VRP_V1` adds every depot to its locations and starts each truck at its own;
  `ProposalMeter` and `ProposalPricer` drive and price each trip from its vehicle's depot
  (`PlanningInput.originOf`). Planning runs stay one per origin - Lurín and Callao plan their own runs
  and share the fleet through the "free vehicle" rule - and the fleet simulator's second-depot scenario
  (ADR-040) is the first caller that plans one fleet out of two warehouses.

### Benchmark

`VrpScaleBenchmarkTest` (`SyntheticPlanningDay`: metropolitan Lima, depot Lurín, one order per stop,
a third with a morning or afternoon window, 30-450 kg, 12 min service, trucks of 4/6/8 t, eight
corridors fanning out of the depot for `HEURISTIC_V1`, seed 42), geodesic distances through the
production chain (`RoutingService.matrix` -> `PlanningTravelResolver`), production defaults. A 100-stop
iteration-bounded version runs in CI (`ciSizedDay`, ~2 s); the full run is manual:

```bash
cd backend/tms-api
./mvnw test -Dtest=VrpScaleBenchmarkTest -Dtms.benchmark=full -Dtms.benchmark.mono=true
# writes target/vrp-benchmark.md; -Dtms.benchmark.sizes=500,800 to run some sizes only
```

Measured 2026-11-30 on an 18-core Apple laptop, JDK 21:

| Stops | Trucks | Matrix legs | Matrix ms | Matrix MB | `HEURISTIC_V1` km | V1 late | `OPTIMIZED_VRP_V1` km | Trips | Late | Unplanned | Solve s | Peak heap MB | km vs V1 | Whole-day km | Whole-day s |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 100 | 10 | 10 100 | 45 | 1 | 711 | 4 | 417 | 6 | 0 | 0 | 5.3 | 265 | -41 % | 417 | 5.0 |
| 300 | 20 | 90 300 | 63 | 10 | 2 237 | 23 | 837 | 13 | 0 | 0 | 13.2 | 729 | -63 % | 871 | 14.5 |
| 500 | 30 | 250 500 | 288 | 29 | 3 729 | 48 | 1 241 | 19 | 0 | 0 | 18.3 | 1 036 | -67 % | 1 324 | 19.8 |
| 800 | 40 | 640 800 | 861 | 80 | 6 185 | 74 | 1 841 | 32 | 0 | 0 | 21.3 | 1 174 | -70 % | 1 895 | 25.4 |
| 800 (`-Xmx768m`) | 40 | 640 800 | 644 | 74 | 6 185 | 74 | 1 842 | 32 | 0 | 0 | 15.7 | 473 | -70 % | - | - |

Solve time varies a few seconds with machine load (the same 800-stop day measured 16.8 s on a quieter
run): the time limit, not the iteration bound, ends a search this large - the trade section 3 states.

"Whole day" is the same tuned jsprit without zones. Before this addendum, with the same matrix forced
complete, `OPTIMIZED_VRP_V1` took 10.4 s / 13.2 s / 27.0 s / 81.5 s for 100 / 300 / 500 / 800 stops
(417 / 965 / 1 601 / 2 579 km) - and in production every day above ~50 places had no distances at
all. Peak heap is the JVM's high-water mark during the solve (garbage included, so it tracks the heap
the JVM was given); the last row is the 800-stop day under `-DargLine=-Xmx768m`, which completes
with the same plan.

### Configuration

| Property | Env | Default |
|---|---|---|
| `tms.routing.matrix-limit` | `TMS_ROUTING_MATRIX_LIMIT` | `250000` (max 1 000 000) |
| `tms.routing.matrix-bulk-threshold` | `TMS_ROUTING_MATRIX_BULK_THRESHOLD` | `2500` |
| `tms.routing.matrix-chunk-origins` | `TMS_ROUTING_MATRIX_CHUNK_ORIGINS` | `100` |
| `tms.planning.optimization.time-limit` | `TMS_PLANNING_OPTIMIZATION_TIME_LIMIT` | `10s` |
| `tms.planning.optimization.time-limit-per-hundred-jobs` | `..._TIME_LIMIT_PER_HUNDRED_JOBS` | `2s` |
| `tms.planning.optimization.max-time-limit` | `TMS_PLANNING_OPTIMIZATION_MAX_TIME_LIMIT` | `30s` |
| `tms.planning.optimization.partition-from-jobs` | `..._PARTITION_FROM_JOBS` | `300` |
| `tms.planning.optimization.jobs-per-partition` | `..._JOBS_PER_PARTITION` | `200` |
| `tms.planning.optimization.parallelism` | `TMS_PLANNING_OPTIMIZATION_PARALLELISM` | `0` = min(4, processors) |

No migration, no new permission, no new metric name (new `outcome` tags on `tms.routing.lookups`:
`over-budget-estimated`, `bulk-estimated`).

### Still not done

Road distances at this size still need a road provider (OSRM, ADR-010 addendum); the estimate is
honest but straight-line. Driver breaks, split deliveries, pickup-and-delivery pairs and
return-to-depot costing stay out, as in section "Consequences".

## Addendum (2026-12-01): one site, one truck; co-located places; service time

Found loading a 377-order simulation (two markets of fifteen stalls) into QAS:

* **Co-located places.** `PlanningTravelResolver` asked routing about each point once but kept only the
  first place on it; every other place on that point had no legs, which read as zero km from everywhere,
  depot included, so the solver scattered a market's stalls across trucks for free. Every place on a point
  now gets that point's legs, and places on one point are a zero leg to each other (a fact of the
  coordinates, not an estimate).
* **One site, one job** (`SiteGrouping`). The orders of one site - the same destination, or places within
  100 m of the site's first place both ways - reach jsprit as **one job** (loads and service summed,
  windows intersected, skills united), so a market or two orders of one customer go on one truck, one
  stop after another. Only when it can be served whole: if no single vehicle takes the summed load or the
  windows do not overlap, the site's orders stay separate jobs as before.
* **Service time.** Automatic planning handed the engines an empty service-minutes map, so every stop cost
  the shift nothing. The snapshot now reads each destination's `service_time_minutes` (`StopServicePort`).
