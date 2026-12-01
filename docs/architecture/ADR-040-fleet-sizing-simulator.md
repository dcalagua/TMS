# ADR-040 - Fleet-sizing simulator

**Status:** Accepted
**Date:** 2026-11-30
**Migration:** none
**Permissions added:** none
**Builds on:** ADR-034 (route optimisation, and its scale addendum), ADR-014 (release and
eligibility), ADR-026 / V48 (own-fleet cost profiles), V39 (rate engine), V73 (emission factors)

## Context

A prospect migrating from Drivin asks the question a routing engine is best placed to answer and
that Drivin answers only by hand: *how many trucks do I need for this day, and what does each
option cost?* - "with 9 we serve everything on time; with 8, four stops are late; that saves
S/ 1 240 a day against today". Every input already exists: the run's eligible orders and free fleet
(ADR-014), a solver that plans a whole day (`OPTIMIZED_VRP_V1`, ADR-034) and holds at 800 stops
(ADR-034 scale addendum), one ruler for any plan (`ProposalMeter`), the price of a proposal
(`ProposalPricer`: rate cards and own-fleet profiles) and emission factors per vehicle type (V73).
What is missing is running the solver several times on the same day with one thing changed.

## Decision

### 1. One endpoint, one run, several scenarios

`POST /api/v1/planning/runs/{id}/fleet-simulation` with `{ "scenarios": [ ... ] }`. Each scenario
changes **one** thing against the run's day as it is:

| Kind | Parameters | What changes |
|---|---|---|
| `CURRENT_FLEET` | - | nothing: today's free fleet. **Always simulated, first (`S0`), as the baseline** |
| `FLEET_SIZE` | `vehicles`, optional `vehicleTypeId` | exactly N trucks: the free fleet (of that type) first, then copies of one of its trucks |
| `VEHICLE_MIX` | `mix: [{vehicleTypeId, count}]` | so many of each type, same rule |
| `WIDER_WINDOWS` | `windowMinutes` | every requested window opened by N minutes each side (never past midnight) |
| `SECOND_DEPOT` | `depotId`, `vehiclesAtDepot` | that many of today's trucks leave from another origin of the company (multi-depot, ADR-034 addendum) |

Per scenario: status (`SOLVED`, `TIMED_OUT`, `INVALID` with a reason), fleet size, copies added,
trucks used, trips, planned / unplanned / late orders, km, driving + service minutes, weight and
volume utilisation, estimated cost and currency (or why there is none), kg CO2e (or null), the
deltas of cost, km and trucks against the baseline, the search time, and `recommended`.

### 2. One day, one ruler

Every scenario plans the same eligible, serviceable orders on the same travel matrix
(`AutoPlanningService.simulationDay`, which also measures any second depot asked for) with
`OPTIMIZED_VRP_V1`, and is measured by `ProposalMeter`, priced by `ProposalPricer` and charged CO2
exactly as an auto-plan preview would be. Orders the calendar keeps off the date are excluded from
every scenario alike and reported once (`excludedByCalendar`), so "everything on time" is not made
impossible by orders no fleet could serve that day.

### 3. Trucks that do not exist

A scenario larger than the free fleet needs copies. A copy has the capacity, type and carrier of a
real truck (the most common type in the free fleet, or the requested type), a deterministic id that
exists only in the response, and is flagged (`virtualVehicles`). It is **priced and charged CO2 as
the truck it copies** - its rate card or own-fleet profile, its type's factor. Pricing follows
`ProposalPricer`'s refusals unchanged: one trip without a price leaves the scenario without a total
(never a partial sum), and different currencies are not added. CO2 follows V73's "no factor, no
figure": one truck without a factor leaves the scenario's CO2 null.

### 4. The recommendation

Among scenarios with every order planned and none late: the fewest trucks used, then the smaller
fleet, then the cheaper, then the shorter. If none is fully on time: the fewest late + unplanned
orders, then fewer unplanned, fewer trucks, cheaper, shorter (`FEWEST_LATE_OR_UNPLANNED`). The UI
builds its sentence from these figures only; with no cost there is no saving in it.

### 5. Bounded and synchronous

Synchronous with a hard cap rather than a job: a simulation is something a planner waits for, and
a job table plus polling would be a second mechanism for a minute of work.

* At most `max-scenarios` (8, baseline included); a request above it is a `400`.
* A total budget (60 s) shared as each search's ceiling: rounds of `parallelism` (2) scenarios, two
  passes each at worst (strict windows, then relaxed), never below `min-scenario-time-limit` (3 s)
  nor above the size-scaled ceiling of ADR-034's addendum.
* A scenario still running at budget + 15 s is reported `TIMED_OUT` and not waited for
  (`budgetExhausted`).
* The database is read before the searches (the day, the assignable fleet) and after them (prices
  and factors, in one read-only transaction); **no connection is held while trucks are routed**.
* Each search is single-threaded and seeded (ADR-034); running scenarios side by side changes no
  answer. Large days are split into zones by the optimiser itself, on its own pool.

`tms.planning.fleet-simulation.*`: `max-scenarios` (8), `total-budget` (60 s, max 5 min),
`parallelism` (2), `min-scenario-time-limit` (3 s), `max-fleet-size` (200).

### 6. Writes nothing; no new permission

No trip, no run change, no audit event: a simulation is a question. A planner who likes an answer
plans the day with the auto-plan as always. Authority is the auto-plan preview's and the engine
comparison's - `planning.plan:read` and `orders.order:read` - so no role has to be re-granted. The
endpoint takes a `CompanyScope`, so a suspended tenant gets `423` like every other POST (ADR-021).

### 7. Frontend

Planificación › «Simulador de flota» (`/planning/fleet-simulator?run=`), also reachable from a
draft plan's board («Simular flota»). The person picks the plan and the scenarios; the answer is a
sentence («Con 9 camiones atiendes todo a tiempo; con 8, 4 paradas tarde; ahorro S/ 1.240/día vs
hoy»), the recommended scenario's KPIs, two charts (late and unassigned stops; cost per day, or km
when a cost is missing - never two axes on one chart) and the comparison table.

## Consequences

* The answer is only as good as the free fleet, the cost profiles and the factors configured: a
  company without own-fleet profiles sees km and trucks but no saving, and the screen says why.
* Copies assume the market has more trucks like the one copied. That is the question being asked;
  the response flags every copy.
* The second-depot scenario assumes the goods are available at that depot. It answers "would a
  second warehouse shorten the routes", not "is the stock there".
* Not done: driver hours, split deliveries, a scenario combining several changes at once, and
  saving a scenario as a plan. Each is a separate request when someone asks.
