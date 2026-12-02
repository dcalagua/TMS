# ADR-039 - Push notifications to drivers (FCM HTTP v1, outbox, no vendor SDK)

**Status:** Accepted. Implemented with migration V88 (renumbered by the integrator if needed).
**Date:** 2026-11-30
**Amended by ADR-044 (V96, 2026-12-02):** «Nuevo viaje» (`TRIP_DISPATCHED`) rings when a trip becomes visible
(confirmed, driver assigned, dispatched by any source), deduped per trip, carrier and driver; recipients are
the carrier's operators and the assigned driver's login only (section 9 superseded); a carrier session may
insert a push for its own visible trip.
**Constrained by:** ADR-001 (React/app -> Spring Boot -> PostgreSQL), ADR-005 (tenant RLS), ADR-018
(carrier portal, carrier-scope RLS, visibility after the warehouse dispatch), ADR-021 (tenant
suspension), ADR-032 (the customer notification outbox this copies), ADR-007/010 (ports, no vendor
lock-in).
**Serves:** `docs/roadmap/2026-12-ANDROID_DRIVER_APP_PLAN.md` phase F5; contract
`docs/integrations/CARRIER_APP_API_V1.md` section 11.

## Context

The native Android driver app (another developer, against `CARRIER_APP_API_V1.md`) polls: the chat,
a new trip, a changed route are seen only when the driver opens the app. Drivin rings the phone. The
office already has the facts - an office chat message (V82), the warehouse dispatch that makes a trip
visible to its carrier (ADR-013/018), a re-sequence of the stops (V78; an en-route re-optimisation is
being added by another workstream) - but no channel to the phone.

## Decision

1. **Devices.** `tms.push_device` (V88): one row per app install registration - user, company, the
   carrier the session acts for, platform (`ANDROID`, `WEB` reserved), the FCM registration token,
   app version, `last_seen_at`, `revoked_at` + reason (`LOGOUT`, `UNREGISTERED`, `REPLACED`). Never
   deleted. API on the carrier portal: `POST /portal/devices` (register or refresh, **idempotent on
   the token's SHA-256**, answers without the token) and `DELETE /portal/devices/{id}` (logout,
   idempotent). Permission `portal.trip:read`, carrier users only. The same token registered by
   another user of the company (a shared phone) revokes the previous registration (`REPLACED`); a
   token live for another carrier answers `409`.
2. **The token is sensitive.** It addresses one phone. Never in a response (no view carries it), a
   log line, an error text (FCM errors are redacted) or a `toString`.
3. **Outbox, never in the request.** `tms.driver_push` is outbox and history. A business module calls
   `shared.notification.DriverPushPublisher` (the shape of `CustomerNotificationPublisher`): one
   `INSERT ... ON CONFLICT (company_id, dedupe_key) DO NOTHING` in the caller's transaction, inside a
   savepoint, swallowing every failure - a push can never fail or slow a chat message, a dispatch or a
   re-sequence. The worker (`DriverPushDispatchService`, `fixedDelay` 5 s) claims with
   `FOR UPDATE SKIP LOCKED` and a lease, resolves **the carrier's live devices at send time** (an
   active carrier membership of an active user is required), sends to each with no transaction open,
   then records: reached at least one phone = `SENT`; none and something retryable = back to `QUEUED`
   with doubling backoff (30 s .. 15 min, 5 attempts); otherwise `FAILED`; no device = `SKIPPED
   (NO_DEVICE)`. At least once; a partial reach is `SENT`.
4. **Suspension.** A suspended tenant (ADR-021) rings nobody: its rows are deferred untouched and leave
   when it is active again. Commercial access (ADR-017) is deliberately not checked - a driver on the
   road is operation, not the commercial surface.
5. **Port, two adapters, no SDK.** `PushNotificationPort`: `LOG` (default; records as sent, nothing
   leaves) and `FCM` - the **FCM HTTP v1 API** (`POST {api}/v1/projects/{project}/messages:send`)
   with an OAuth 2.0 access token obtained by the **service-account JWT bearer grant** (RS256 JWT,
   scope `firebase.messaging`, signed with the JDK, exchanged at `oauth2.googleapis.com/token`), cached
   until a minute before expiry and refreshed once on a `401`. No Firebase Admin SDK, no Google auth
   library: the JDK `HttpClient` and `Signature` are enough and add no dependency. Credentials:
   `TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON` (whole key file) or project id + client e-mail + PKCS#8 key.
6. **Dead tokens revoke.** `UNREGISTERED` (404), `SENDER_ID_MISMATCH` (403) and an `INVALID_ARGUMENT`
   about the registration token mark the device `revoked_at`, reason `UNREGISTERED`. 429/5xx retry;
   any other refusal is final.
7. **Triggers (planning, `DriverPushTrigger`).** A trip rings its carrier **only when the portal shows
   it** (ADR-018: not DRAFT/CANCELLED and a current warehouse dispatch on file) - a push that opens on
   "trip not found" is worse than none:
   - `TRIP_DISPATCHED` - the warehouse dispatch that makes the trip visible («Nuevo viaje SH-…»);
     dedupe per trip and carrier, so revisions ring once;
   - `CHAT_MESSAGE` - every office message in the trip chat (V82), preview = the office's own text;
     a carrier's own message rings nobody (the office has its bell);
   - `STOPS_RESEQUENCED` - the office applied a new stop order to a visible trip
     (`TripSequenceOptimizationService.apply`); the en-route re-optimisation calls the same
     `DriverPushTrigger.stopsResequenced` / `DriverPush.stopsResequenced`.
8. **Payload.** Spanish title and body composed where the fact happens (`DriverPush` factories), and
   `data {type, tripId, stopId?, pushId}` (strings), Android `priority HIGH`, channel `tms_driver`,
   `collapse_key` per trip and type. Nothing personal beyond what the driver already sees in the
   portal: no customer phone, no address, no price.
9. **Recipients.** Every live device of the trip's carrier. TMS has no link from a fleet `driver` to an
   app user, so a carrier with several drivers rings them all for each of its trips; narrowing to the
   assigned driver needs that link and is a later, additive change.
10. **Tenancy.** `p_tenant_company_scope` on both tables (ADR-005). `push_device`: RESTRICTIVE
    `carrier_id = tms.current_carrier_id()` for a carrier session. `driver_push`: a carrier session
    reads and writes nothing (every pushing fact today is the office's). No permission added.

## Out of scope

- **Web Push for the PWA** (the web carrier portal). `platform = WEB` is accepted and stored but never
  targeted; Web Push needs VAPID keys, a service-worker push handler and per-browser subscriptions,
  and is a separate decision.
- iOS/APNs (no iOS app), topics, scheduled or silent pushes, per-user notification preferences, a
  history screen of pushes.

## Consequences

- The driver app gets real-time nudges with zero coupling to Firebase in business code; switching
  provider is one adapter.
- Delivery is best effort and at least once; the app must treat a push as "go and read", never as
  the data itself (it re-reads `GET /portal/trips/{id}` or the chat).
- Operators hold one more secret (the service-account key) in the deployment's secret store.
- Metrics: `tms.driver_push.queued|queue_failed|sent|failed|device_revoked` (OBSERVABILITY.md).
