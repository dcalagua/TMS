# ADR-010 - Routing is a port with a working local implementation

**Status:** Accepted - 2026-08-28
**Migration:** V38
**Follows:** ADR-007 (tracking provider port), whose reasoning this reuses deliberately.

## Context

The only distance in TMS was `route.reference_distance_km` (V8): a number typed onto a master
route. It answers "roughly how long is this corridor" and nothing else.

Four things are about to need more than that, and none of them can be built on a master-data column:

- **Planning V2** scoring a proposal on kilometres and duration needs the distance between *these
  two stops*, which no master route knows.
- **Per-km rating** (V30's `RateComponent.DISTANCE`) multiplies a distance to produce **money**, and
  today that distance may be absent, stale, or about a different corridor.
- **Stop sequencing** needs an N x N matrix over a shipment's own destinations.
- **ETA** needs the drive from where a vehicle is *now*, which is not master data at all.

## Decision

**A `RoutingPort` in `shared.reference`, a `routing` module that implements it with a cache, and a
`RoutingProviderAdapter` seam with exactly one shipped implementation: a local geodesic estimator.**

### No vendor adapter, and that is the same call ADR-007 made

Writing one against a specific mapping service needs a concrete customer requirement, an API key
held somewhere real, and a decision about what a per-request cost is worth. None of those exist.
What the boundary buys is that writing it later changes one package: caching, timing, counting,
timeout handling and fallback already happen *around* whatever sits behind the adapter.

### The local estimator is not a stub

Great-circle distance × 1.30 road factor, divided by a speed chosen from two bands (25 kph under
15 km, 60 kph above). With no vendor configured it is the whole of routing, and it works. **Two
bands rather than one** because a 3 km city delivery and a 300 km line-haul do not average the same
speed, and assuming they do makes every urban round trip look about an hour shorter than it is -
which would then be planned as if it fitted in a shift.

### Routing never fails a decision

A provider that times out, a location with no coordinates, no provider at all: each yields either an
estimate that admits it is an estimate or an empty `Optional`, never an exception. Distances inform
planning, pricing and ETAs; they do not get to stop a planner from planning. ADR-007's rule for
positions, applied to distances.

### Haversine in Java, not PostGIS

`tms.location` already carries a generated `geography(Point)`, and `ST_Distance` would be about 0.3%
more accurate - a spheroid against a sphere. That difference is noise beside the 30% road factor,
which is the dominant error by two orders of magnitude. Paying a database round trip per leg for
0.3% on top of a 30% approximation buys nothing, and it would cost the property that makes the
calculation reproducible and unit-testable without a database. **PostGIS earns its place where the
question is genuinely spatial** - containment, for the geofences of JOB 10 - and adding a geometry
column here to look modern would cost an index nothing reads.

### The cache is company-scoped

The distance between two points is a fact about the world, not about a tenant, so a global cache
would be defensible on the merits and would hit more often. It is scoped anyway: the coordinates are
a tenant's master data, and a shared table keyed on them would let one company's warehouse
coordinates be inferred from another's cache reads. The cost is computing a shared road once per
company; the alternative is explaining a cross-tenant inference channel that exists to save
arithmetic.

### The invariant that a `CHECK` cannot express, expressed in the database anyway

`uq_travel_estimate_leg` is on **database-generated** grid columns (`round(x, 4)`, about 11 m), not
on values the application rounds. Two application instances cannot round differently and each keep a
copy of the same leg, and a lookup cannot disagree with an insert about what "the same point" means -
a defect that would look like a working cache that silently never hits.

### A read-only transaction reads the cache and never writes it

*Added 2026-09-15 (RC-1).* `RoutingPort.estimate` and `matrix` are `REQUIRED` and join the caller's
transaction. Where that transaction is read-only - `AutoPlanningService.preview`, `TripService.get`
and the other `readOnly = true` readers that measure a trip - the connection is `BEGIN READ ONLY`,
and storing a missed leg made PostgreSQL refuse with `25006` and abort the caller's transaction.
The auto-plan preview failed on any cold leg, which broke "routing never fails a decision".

Routing now checks `TransactionSynchronizationManager.isCurrentTransactionReadOnly()` before storing:
the leg is computed and served exactly as before, and simply not remembered. An expired row is not
refreshed either, not even in memory. Rejected: catching the error (the transaction is already
aborted by then), and a `REQUIRES_NEW` cache write (a second pool connection per request while the
first is held, which under concurrent planners is a pool deadlock). The cost is that a read-only
reader never warms the cache; read-write paths still do, and the skipped writes are counted.

## A defect this ADR exists partly to record

The first version of `RoutingSource` had three values: `PROVIDER`, `FALLBACK`, `CACHE`. Serving a
cached row overwrote its source with `CACHE`, which **silently laundered a straight-line estimate
into something indistinguishable from a measured road** the moment it was stored. The smoke run
caught it on the second HTTP read of the same trip.

The fix is the design: *how a number was produced* (`source`) and *where this read came from*
(`servedFromCache`) are two independent facts and are now two fields. `TravelEstimateRow.toEstimate`
preserves the stored source. A per-km charge computed from a straight line stays visibly computed
from a straight line for as long as it exists.

## Consequences

- Every estimate carries `provider`, `source` and `servedFromCache`, and all three travel into
  whatever consumed them. "How much of tonight's plan rests on straight lines" is countable.
- Metrics: `tms.routing.lookups` (hit / miss / expired / fallback / unknown / same-point / raced /
  not-stored-read-only),
  `tms.routing.provider.calls` (ok / empty / error, tagged by provider), plus timers for provider
  calls and whole matrices.
- `TripRoutingService` is the first consumer: a trip's planned distance and drive time, on the trip
  detail view and the workspace. Planning V2, rating, sequencing and ETA attach to the same port.
- The cache is a cache: rows are disposable, `tms_app` may `DELETE`, and `evictExpired` is exposed
  for a deployment-owned sweep rather than run on the read path.

## Deliberately not decided here

- **No route polyline.** Drawing the road on a map would multiply the table by three orders of
  magnitude and nothing asks for it.
- **No traffic or time-of-day model.** Without a provider behind it that would be inventing
  precision.
- **No return leg.** Whether a vehicle goes back to base is a fleet policy this product does not
  model; adding one nobody asked for would inflate every trip figure by roughly half.

---

## Addendum (2026-11-30) - a road adapter (OSRM) and a geocoding port

**Status:** Accepted - 2026-11-30
**Migration:** V79 (`tms.location` geocoding provenance)

### Why the "no vendor adapter" objection no longer holds

The objection above was three things missing: a customer requirement, an API key held somewhere
real, and a decision about a per-request cost. Route optimisation (being built on this port in
parallel) is the requirement: sequencing on straight lines × 1.3 produces sequences a driver can see
are wrong. **OSRM removes the other two**: it is an open-source engine the deployment runs itself on
an OpenStreetMap extract - no key, no per-request cost, and no tenant coordinate leaves the
deployment. So the first road adapter is OSRM, and a commercial one (Google Routes, HERE) remains a
customer decision.

### What was decided

1. **`OsrmRoutingProvider`** (`routing.infrastructure`), selected by `tms.routing.provider=OSRM`
   (`@ConditionalOnProperty`). Default `GEODESIC` creates no bean: behaviour is byte-for-byte today's.
   - One leg: `GET /route/v1/{profile}/{lon,lat;lon,lat}?overview=false`.
   - A matrix: `GET /table/v1/{profile}/{coords}?sources=..&destinations=..&annotations=duration,distance`,
     split into blocks of `max-table-locations / 2` sources × destinations so it never exceeds the
     server's `--max-table-size`.
   - Metres → km to 3 decimals; seconds → whole minutes rounded **up** (the local estimator's rule).
   - `NoRoute` / a null table cell is an *answer* ("no road"), not a failure: the leg is absent and
     `RoutingService` estimates it locally.
2. **`RoutingProviderAdapter.matrix(origins, destinations)`**, a default method (leg by leg) that a
   road adapter overrides with one table call. The local estimator overrides it too, explicitly.
   **`RoutingService.matrix` is batched**: cache lookups per leg as before, then *one* provider
   table request for all the misses, then the local estimate for whatever the provider left out.
   `RoutingPort` itself did not change - it already had `matrix`.
3. **Provenance is the existing pair, not a new enum.** `RoutingSource.PROVIDER` is "distancia por
   carretera", `RoutingSource.FALLBACK` is "estimación en línea recta". The provider name
   (`OSRM_DRIVING`, `LOCAL_GEODESIC_V1`) is part of the cache key, so switching to OSRM never serves a
   cached straight line as a road; old rows expire on their own. No schema change to
   `tms.travel_estimate` was needed.
4. **Routing still never fails a decision.** Errors, timeouts, 5xx, malformed JSON: the adapter
   returns empty (never throws), the leg falls back to the local estimate marked `FALLBACK`.
   `RemoteRoutingProviderSupport` adds a small **circuit breaker** (3 consecutive failures → not asked
   for 30 s) so a down OSRM costs one timeout, not one per leg of a 50 × 50 matrix.
5. **A defect closed on the way.** With a provider configured, a leg it cannot answer is stored
   under the *local* provider's name; the next lookup (under the provider's name) misses, and a blind
   insert would hit `uq_travel_estimate_leg`, which in PostgreSQL aborts the caller's whole
   transaction. `RoutingService` now finds and refreshes the existing fallback row instead.
6. **One more vendor is one more class.** A Google/HERE adapter extends
   `RemoteRoutingProviderSupport`, implements `isConfigured`, `fetchRoute`, `fetchMatrix`, is
   `@ConditionalOnProperty(havingValue = "GOOGLE")`, and registers its own properties in
   `RoutingConfig`. No caller changes. Not implemented here.

Configuration (`application.yml`, all with env overrides):

| Property | Env | Default |
|---|---|---|
| `tms.routing.provider` | `TMS_ROUTING_PROVIDER` | `GEODESIC` |
| `tms.routing.osrm.base-url` | `TMS_ROUTING_OSRM_BASE_URL` | empty (= behaves as GEODESIC, logs a warning) |
| `tms.routing.osrm.profile` | `TMS_ROUTING_OSRM_PROFILE` | `driving` |
| `tms.routing.osrm.connect-timeout` / `request-timeout` / `matrix-timeout` | `TMS_ROUTING_OSRM_*` | `2s` / `5s` / `20s` |
| `tms.routing.osrm.max-table-locations` | `TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS` | `100` |
| `tms.routing.osrm.failure-threshold` / `cooldown` | `TMS_ROUTING_OSRM_*` | `3` / `30s` |

### How to run OSRM (documentation only - no map is downloaded by the build)

Geofabrik publishes daily OpenStreetMap extracts per country. Peru and Ecuador are both under
South America:

- Peru: `https://download.geofabrik.de/south-america/peru-latest.osm.pbf` (~250 MB)
- Ecuador: `https://download.geofabrik.de/south-america/ecuador-latest.osm.pbf` (~150 MB)

With the `osrm/osrm-backend` image and the MLD pipeline (fast to rebuild, supports `/table`):

```bash
mkdir -p osrm-data && cd osrm-data
curl -LO https://download.geofabrik.de/south-america/peru-latest.osm.pbf
docker run --rm -t -v "$PWD:/data" osrm/osrm-backend osrm-extract -p /opt/car.lua /data/peru-latest.osm.pbf
docker run --rm -t -v "$PWD:/data" osrm/osrm-backend osrm-partition /data/peru-latest.osrm
docker run --rm -t -v "$PWD:/data" osrm/osrm-backend osrm-customize /data/peru-latest.osrm
docker run -d --name osrm -p 5000:5000 -v "$PWD:/data" osrm/osrm-backend \
    osrm-routed --algorithm mld --max-table-size 200 /data/peru-latest.osrm
# then: TMS_ROUTING_PROVIDER=OSRM TMS_ROUTING_OSRM_BASE_URL=http://localhost:5000
#       TMS_ROUTING_OSRM_MAX_TABLE_LOCATIONS=200
```

- Peru needs roughly 4-6 GB of RAM to extract and ~1.5 GB to serve; Ecuador about half. For both
  countries run two `osrm-routed` containers (one per extract) - or merge the extracts with
  `osmium merge` first - and point each deployment at the one its companies operate in.
- Rebuild weekly (or monthly) from a fresh extract; nothing in TMS needs to know, and cached legs
  refresh within `tms.routing.cache-ttl` (30 days).
- Smoke test: `curl "http://localhost:5000/route/v1/driving/-77.0428,-12.0464;-77.1328,-12.0528?overview=false"`
  must answer `"code":"Ok"`.

### The geocoding port (B7)

Coordinates were typed by hand. **`GeocodingPort`** (`shared.geocoding`, alongside `EvidenceStoragePort`)
turns an address into ranked candidates, each with **precision** (`ADDRESS`, `STREET`, `LOCALITY`,
`REGION`), a 0-1 **confidence** and the **provider** name. Same shape as routing: a do-nothing
default and one adapter for a service anybody can run.

- `tms.geocoding.provider=NONE` (default): `DisabledGeocodingAdapter`, makes no call, answers
  `UNAVAILABLE`. Today's behaviour; the location form still has its map.
- `NOMINATIM`: `NominatimGeocodingAdapter`, `GET {base-url}/search?format=jsonv2`. **Usage policy
  enforced in code:** requests serialised at `min-interval`, never below 1 s against
  `nominatim.openstreetmap.org` whatever is configured; a generic `User-Agent: TMS-by-EBIM/1.0`
  (never a person or customer); only explicit actions call it (a person pressing "Ubicar en el
  mapa", or a bounded bulk batch) - no autocomplete. `base-url` points it at a self-hosted Nominatim
  for volume. Precision comes from `place_rank`; never throws (`UNAVAILABLE` instead).
- What is sent: the address parts of a location only - no company, user or customer name.
- A Google/HERE geocoder is one more `GeocodingProperties.Provider` constant and one more arm in
  `GeocodingConfig`.

**Provenance on the location (V79):** `geo_source` (`MANUAL` | `GEOCODED` | `FIELD_CAPTURED`),
`geo_precision`, `geocoded_at`, all nullable, **no backfill** (NULL = not recorded). CHECKs refuse
provenance without coordinates, precision on a manual point, and `geocoded_at` on a non-geocoded
one. `Location` keeps them in step: a point that moves without saying how becomes `MANUAL`, a cleared
point loses its provenance, an unchanged point keeps it.

**Endpoints** (all `masterdata.location:manage`, company-scoped, audited as `UPDATE` with
`geoSource`/`geoPrecision`/provider in the metadata):

- `POST /api/v1/masterdata/locations/geocode-preview` - address → candidates; writes nothing.
- `POST /api/v1/masterdata/locations/{id}/geocode` - apply the candidate the person chose.
- `POST /api/v1/masterdata/locations/geocode-missing` - one bounded batch (`bulk-batch-size`,
  default 25) of the company's active locations without coordinates, keyset-paged by code
  (`afterCode` / `nextAfterCode`). **Applies only an unambiguous street-or-better match**
  (`GeocodeDecision`): a district centre, or two equally trusted candidates more than 1 km apart, is
  reported `AMBIGUOUS` for a person to resolve on the map; no match / no address / provider down is
  `FAILED`. A wrong point is worse than no point - no point shows as "unmeasurable", a wrong one is
  routed and priced as if it were right. The batch calls the provider outside any transaction and
  writes each accepted point in its own short one, so a slow geocoder never holds a connection.

### Still deferred

Route optimisation itself (separate workstream, consumes `RoutingPort.matrix`), route polylines on
the map, traffic/time-of-day models, and automatic arrival detection (ADR-011).
