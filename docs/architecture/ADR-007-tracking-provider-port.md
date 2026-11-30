# ADR-007 - Tracking is a normalised contract behind two ports, with no vendor adapter in V1

- Status: Accepted
- Date: 2026-08-21
- Relates to: `CLAUDE.md`'s "Deferred by decision" list, which names GPS/telematics and requires an
  ADR before it is introduced; ADR-006 (the same port-with-a-disabled-default pattern, for evidence
  storage); ADR-003 (Organization/Company tenancy); ADR-005 (tenant RLS).

## Context

TMS can answer "what happened at each stop" (migration V27) and "what was handed over" (V28), and
both answers come from a person pressing a button. Between two stops - which is most of a delivery
day - the record is silent, and the question a customer service desk actually spends its day on
lands in that silence:

> "the customer is on the phone asking where the delivery is, and the driver is not picking up."

That is the concrete requirement `CLAUDE.md` asks for before GPS may be introduced. It is also,
notably, **not** "put a truck on a map": the map is the presentation, the requirement is that
somebody at a desk can answer a question without phoning a moving vehicle.

The trap in front of this feature is not technical, it is commercial. Every prospect has, or will
have, a telematics vendor, and no two of them have the same API. The usual way this gets built is:
a customer arrives with a contract, an adapter is written against that vendor's JSON, and because
it is the only one, its field names, its polling model and its quirks become the internal model.
The second vendor then arrives and is either translated into the first vendor's shape - which
misrepresents it - or bolted on beside it, and the product now has two tracking subsystems.

Three ways this normally goes, two of which are expensive to undo:

1. **Build against the first vendor.** Fastest to a demo, and the point at which the internal model
   stops being ours. Undoing it later means changing every reader.
2. **Ship nothing until a vendor is signed.** Leaves the sales conversation with "no tracking", and
   guarantees that when a vendor *is* signed, (1) happens under a deadline.
3. **Build the abstraction with no vendor behind it.** Costs a normalised contract and a table now;
   makes the first vendor an implementation instead of a definition.

## Decision

Take (3). Introduce a `tracking` module that owns a normalised position contract, its storage, its
sampling policy and its read, and **no vendor code at all**. Vendors attach at two ports, chosen to
match the two shapes telematics providers actually come in:

- **Push** - `shared.reference.TrackingIntakePort`, implemented by `tracking`, called by
  `integration`'s machine-to-machine endpoint `POST /integration/v1/tracking/positions` under the
  new `integration.tracking:write` scope. **This half works today**: a provider, or a customer's own
  middleware, posts positions and TMS stores them. No vendor-specific code is required for it,
  because the wire contract is TMS's own.
- **Pull** - `tracking.domain.TrackingProviderPort`, whose only implementation
  (`DisabledTrackingProvider`) answers "not enabled" and returns nothing. This is the half with no
  vendor behind it. The interface exists so the first vendor implements an interface rather than
  becoming one.

The normalised contract is `shared.reference.TrackingReport`: shipment number, provider slug,
`occurredAt`, latitude, longitude, optional speed and heading, an optional external vehicle
reference and an optional correlation reference. Nine fields, and the omissions are deliberate -
odometer, fuel, engine hours, harsh-braking counters and driver-behaviour scores are what every
vendor also offers, none of them answers a transport question TMS asks, and several are personal
data about an employee.

Three rules the module keeps, and they are what make it safe to run:

1. **Positions inform people; people record facts.** No status is derived from a position, no stop
   is closed by one, no exception is opened by one, and no timeline entry is written for one. A
   vehicle standing at a customer's gate and a vehicle standing in traffic outside it produce the
   same point. Losing `tms.tracking_position` entirely would cost a map and no business fact.
2. **The tenant comes from the credential, never from the payload.** `provider` is a label on the
   data, and a shipment is resolved by number *inside* the caller's company - so a payload naming
   another tenant's shipment gets exactly what a payload naming a nonexistent one gets.
3. **Intake decides what is kept.** At most one position per configured interval per (shipment,
   feed); denser points are accepted and dropped rather than refused. A partner never has to
   reconfigure their equipment to talk to us, and the table's size is a function of the fleet
   rather than of a vendor's default push rate.

Storage is `tms.tracking_position` (migration V29) rather than the unused latitude/longitude columns
on `tms.transport_event`. Those two columns stay what V27 made them - the optional position of a
*reported fact* - because a feed differs from a log in volume (~500 points against ~12 events per
trip-day), in attribution (a log requires an actor; a measurement has none) and in lifetime (a log
is kept forever; a feed is purged).

Reading is `GET /tracking/trips/{tripId}` under `monitoring.transport:read` - a permission that has
been in the catalogue since V3 and granted to the seeded roles since V5, and which until now had no
endpoint behind it.

## Consequences

**Positive.**

- Tracking is sellable now. A prospect with any telematics vendor - or with none, using their own
  middleware - can be onboarded by pointing that vendor's webhook at one documented endpoint, with
  no code written by us.
- The first vendor adapter, when it comes, is one class in `tracking.infrastructure` and no change
  to any caller. So is the second.
- The blast radius is bounded by construction. Because nothing in TMS reads positions except the
  screen that draws them, a broken, hostile or absent feed cannot corrupt a delivery record, block a
  dispatch or change a lifecycle.
- `monitoring.transport:read` finally means something, and no company has to be granted a new
  permission to get the feature.

**Negative, and accepted.**

- `TrackingProviderPort` has no working implementation, which is an interface designed without the
  feedback of one. That is the cost of (3) over (1), and it is bounded by the interface being three
  methods wide and by the push half - the one with real traffic - not going through it.
- A pulled position is returned and not stored (`TrackingQueryService`), so a pull deployment has no
  history. Persisting it would mean a GET that writes; the right home is a poller with its own
  schedule and quota, which is the next decision and is deliberately not pre-empted here.
- No scheduled retention sweep ships with this. The `DELETE` grant exists for one and the policy is
  documented (`docs/domain/TRACKING_V1.md`), but TMS has no job scheduler, and introducing one -
  with the multi-instance locking that implies - is a bigger decision than this table justifies.
  Until then, retention is an operational task.
- A concurrent double-delivery of the same instant loses the unique-index race and fails that one
  delivery with a 500, which the sender's retry resolves as duplicates. Accepted rather than solved,
  because the alternative (locking per shipment on a write path designed for volume) costs more than
  the race does.

## Alternatives considered

- **Write an adapter for a named vendor now.** Rejected: no customer has one signed, and the first
  adapter written without an interface *is* the interface (Context (1)).
- **Reuse `tms.transport_event`'s position columns.** Rejected on volume, attribution and lifetime -
  see Decision. It would also make the timeline query, which a dispatcher runs constantly, scan a
  table that is 98% pings.
- **Accept positions on a user-token endpoint too, "for testing".** Rejected: that is a driver app,
  which TMS does not have, and a test-only write path is how an effectively unauthenticated write
  path gets into a product.
- **Derive stop arrivals from positions (geofencing).** Rejected for V1 and recorded in V29's
  "Deliberately NOT here": it is buildable on this data, and it moves accountability for the delivery
  record from the person who reported it to a box on a windscreen. That is a conversation with a
  customer, not a schema change.
- **Store the raw provider payload for debugging.** Rejected: a telematics document routinely
  carries the driver's identity, their device identifiers and their movements off shift. TMS keeps a
  correlation *reference* instead, which answers "we sent it and you do not have it" without holding
  personal data it has no purpose for.

## Addendum (2026-11-30) - the first vendor adapters: Geotab, Wialon and a signed generic webhook

- **Status:** Accepted and implemented (V85)
- **Relates to:** ADR-033 (live fleet map; positions only while `IN_TRANSIT`), ADR-021 (tenant
  suspension), ADR-005 (tenant RLS), V35 (`WebhookSecretCipher`, the deployment key).
- **Contract for vendors:** `docs/integrations/GPS_PROVIDERS_V1.md`

### The concrete requirement

This ADR said the first vendor adapter would wait for a concrete customer requirement. It arrived with
the same prospect that lifted the live fleet map (ADR-033): an operation migrating from Drivin (driv.in),
whose fleets already report to commercial GPS platforms - Geotab, Wialon-based resellers, Sitrack,
Wisetrack, Tracktec, Drivetech - and which will not ask every carrier to install a phone app when the
trucks already carry a tracker. Drivin integrates those vendors; a TMS that cannot is not a candidate.

### Which vendors, and why only two adapters

- **Geotab** - MyGeotab JSON-RPC (`POST <server>/apiv1`): one documented, stable API, large in LatAm
  mining and distribution fleets. Polled.
- **Wialon** (Gurtam) - Remote API (`/wialon/ajax.html`). Many Latin American "GPS companies" are
  Wialon resellers under their own brand, so one adapter reaches a large share of the region's fleets
  through the reseller's own host (Wialon Local) or Gurtam hosting. Polled.
- **A signed generic webhook** for everybody else. Sitrack, Wisetrack, Tracktec and Drivetech all offer
  "HTTP forwarding" of positions; none has an API worth a bespoke adapter until a customer pays for it.
  Each company creates a webhook connection, gets a URL and a signing secret, and optionally a small
  field mapping (dotted paths, no expressions) so the vendor need not change its document.

A vendor-specific adapter beyond these still needs its own concrete requirement; the generic webhook
is the default answer.

### The pull port, in the shape vendors actually have

`TrackingProviderPort` (above) was drawn as "the position of one trip, on request, one provider per
deployment". Real vendors answer "every device of this account, since then", with one credential per
*customer account*. So the adapters implement `tracking.domain.GpsProviderClient` -
`listDevices(account)` and `fetchPositions(account, since)` - per company connection, and they throw a
typed `GpsProviderException` (`AUTH`, `RATE_LIMITED`, `UNAVAILABLE`) instead of answering empty, because
the poller must know why to back off and the administrator must be told. `TrackingProviderPort` and
`DisabledTrackingProvider` are unchanged: polled positions are now **stored** by a poller - the "poller
with its own schedule and quota" this ADR named as the next decision - so the per-trip read finds them
in the table like pushed ones and never needs the fallback.

### Per-company connections (V85)

- `tms.gps_provider_connection`: provider (`GEOTAB` | `WIALON` | `GENERIC_WEBHOOK`), display name,
  enabled, `source_slug` (the `tracking_position.provider` label: `geotab`, `wialon`, or the vendor's
  name for a webhook, e.g. `sitrack`; the reserved `carrier-portal`, `carrier-app`, `demo-simulator`
  are refused), endpoint, sealed credential + hint, field mapping, poll interval (30-3600 s), and the
  poller's bookkeeping (next poll, lease, cursor, last status/error, consecutive failures, circuit).
- `tms.gps_device_mapping`: vendor device -> TMS vehicle, unique per connection on both sides; a row
  without a vehicle is a device the webhook reported and nobody mapped yet.
- RLS per ADR-005 (`p_tenant_company_scope`) plus the restrictive carrier policy: a carrier session sees
  no telematics account. No new permission: `integration.client:read|manage` - holding a vendor
  credential is holding a machine credential.

### Secrets

The server must *use* a vendor credential (log in to Geotab, present a Wialon token, compute an HMAC),
so it cannot be a hash. It is sealed with the existing V35 scheme and key (`WebhookSecretCipher`,
AES-256-GCM, `TMS_WEBHOOK_SECRET_KEY`), reached through a new port `shared.reference.CredentialSealPort`
implemented by `integration`'s `WebhookSecretVault` - one key and one class that can decrypt, not two.
Credentials are write-only: no view returns them, an edit with empty fields keeps them, the audit trail
records that they changed (`GPS_PROVIDER_CONNECTION`, `CREDENTIAL_ROTATE`) and never what they are, and
the only secret TMS generates - the webhook signing secret - is shown once, on creation or rotation.
Without the key no connection can be created (503 `feature-not-configured`).

### The poller

`GpsPollingService`, timer `GpsPollScheduler`; **off by default** (`tms.gps.polling.enabled=false`)
because a poll spends the customer's vendor quota. One pass claims due connections across tenants in a
single `UPDATE ... WHERE id IN (SELECT ... FOR UPDATE SKIP LOCKED) RETURNING`, which also advances
`next_poll_at` by the connection's interval and takes a lease - so several instances never poll one
account twice and a dead node's claim expires. Per connection: an organization suspended under ADR-021
is skipped (`SKIPPED_SUSPENDED`); the vendor is called outside any transaction as the connection's
company (`SystemJobAuthentication`, so RLS applies); failures are recorded, and after
`failures-to-open` (5) in a row the connection's circuit opens for `open-for` (15 min); a rate-limited
vendor waits for its `Retry-After` or `rate-limit-backoff`. Geotab sessions are reused per connection
and re-authenticated once on `InvalidUserException`; federation redirects (`path` other than
`ThisServer`) are followed only to hosts under `tms.gps.geotab.allowed-hosts`. Wialon sessions get the
`avl_evts` keep-alive when idle and one re-login on error 1. Every endpoint an administrator types is
held to https and to the public internet (`GpsEndpointPolicy`, the `WebhookTargetPolicy` reasoning).
Metrics `tms.gps.polls`, `tms.gps.poll.duration`, `tms.gps.positions`, `tms.gps.webhook.requests`
(`docs/operations/OBSERVABILITY.md`).

### The generic webhook

`POST /integration/v1/gps/{connectionId}/positions` on its own security chain (ordered before the
integration chain, same hardening, the commercial-access and tenant-suspension filters after
authentication). The URL names the connection; `X-TMS-Signature: t=<unix>,v1=<hex HMAC-SHA-256 of
"<t>.<raw body>">` with the connection's secret proves the sender (the scheme of TMS's own outbound
webhooks, seen from the other side), within a 5-minute replay window. Every refusal - unknown, disabled
or non-webhook connection, bad signature, stale timestamp - is the same 401.

### What does not change - the three rules above

1. **Positions inform people; people record facts.** Every vendor position goes through
   `TrackingIntakePort.record` (the *strict* path: one point per sampling interval per feed, older
   points `STALE`); nothing derives a status, closes a stop or writes a timeline entry from one. The
   integration test asserts the stop is still `PENDING` after GPS positions.
2. **The tenant comes from the credential.** Polled: the connection's company. Pushed: the company of
   the connection whose secret signed the request - never anything in the body.
3. **Intake decides what is kept**, and now also **who**: a position is relayed only for a mapped
   device whose vehicle has a trip `IN_TRANSIT` (`TripTrackingLookupPort.findOnRoadByVehicleIds`).
   Unknown devices, unmapped devices and vehicles off the road are counted and dropped, never stored -
   ADR-033's privacy rule (no off-duty positions) applied to vendor feeds.

### Not done

- No history backfill for Wialon (the Remote API search returns the last position per unit; a
  `messages/load_interval` backfill is possible later). Geotab backfills through `LogRecord` with
  `fromDate`, bounded by `tms.gps.polling.max-backfill`.
- No Geotab `GetFeed` version tokens: `fromDate` with a small overlap is simpler and the intake
  deduplicates.
- No preset field mappings per vendor; the mapping is typed once per connection.
- No change to retention (`docs/domain/TRACKING_V1.md` section 5).
