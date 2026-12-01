# Security review - new surfaces (2026-11-30)

Scope: `git diff d84e9a5..feature/tms-vs-drivin` (86 commits, migrations V77-V89), reviewed for attack
surface in this order: anonymous routes, AI surfaces, outbound calls / SSRF, carrier portal, secrets at rest,
migrations. Fixes are on branch `fix/security-review-new-surfaces` (based on `feature/tms-vs-drivin`).
No migration was needed: every fix is in Java or configuration.

File references are to the code **before** the fix (base `1cff7e4`), paths relative to
`backend/tms-api/src/main/java/com/ebim/tms/` unless stated.

## Summary

| ID | Severity | Area | Finding | Status |
|---|---|---|---|---|
| NS-01 | Medium | Anonymous routes | Unbounded request bodies on the anonymous chains (public tracking, shop webhooks) | Fixed |
| NS-02 | Medium | Anonymous routes | Client address taken from the caller-written leftmost `X-Forwarded-For`; every per-address limit bypassable | Fixed |
| NS-03 | Medium | Carrier portal | A driver could post positions under a telematics feed's provider slug | Fixed |
| NS-04 | **High** | AI uploads | Pixel bomb in the document reader: unbounded `ImageIO.read`, OOM on the shared heap, even with AI off | Fixed |
| NS-05 | Medium | AI / imports | Crafted `.xlsx` (inflation, far rows, far columns) exhausts the heap | Fixed |
| NS-06 | Medium | AI budget | Carrier-scoped budget check saw only its own carrier's rows; concurrent calls overshot the budget | Fixed |
| NS-07 | Medium | Secrets / SSRF | Changing a GPS/Odoo endpoint without re-entering the secret delivered the stored credential to the new host | Fixed |
| NS-08 | Medium | Outbound | Answers from tenant-chosen servers read unbounded in size and time | Fixed |
| NS-09 | Low | Secrets | `OrderConnectorRequest.toString` printed the secret | Fixed |
| L-01 .. L-31 | Low / Info | various | See "Low findings" | Listed (accepted or follow-up) |

No critical finding. No cross-tenant or cross-carrier read or write, no IDOR and no path traversal was found
on the new surfaces; the filter-chain matchers are disjoint and every new table has RLS with a correct tenant
policy (see "Verified").

---

## Fixed findings

### NS-01 - Medium - Unbounded bodies on anonymous chains

- **Where:** `integration/connector/api/CommerceWebhookController.java:44,54` (`@RequestBody byte[]`);
  `orders/api/PublicTrackingController.java:98,131` (JSON bodies) on `PublicTrackingSecurityConfig`'s chain.
- **Exploit:** both chains answer before any credential is checked, and Tomcat bounds only form posts. Any
  caller - with any connector UUID, or any tracking token - could make the server buffer an arbitrary body
  (`ByteArrayHttpMessageConverter` reads it whole before the HMAC or the token is looked at; Jackson accepts
  strings up to 20 MB). A handful of concurrent multi-hundred-MB POSTs exhausts the heap shared by every
  tenant.
- **Fix:** `shared/security/BoundedBodyFilter` reads at most `limit + 1` bytes (not trusting
  `Content-Length`) and answers `413 payload-too-large`; installed on the public area (16 KB) and the shop
  webhook chain (2 MB). The GPS webhook chain already bounded its body.
- **Tests:** `BoundedBodyFilterTest` (declared, chunked, GET); `PublicTrackingSecurityTest.oversizedAnonymousBodiesAreRefused`;
  `OrderConnectorIntegrationTest.signatureAndRoutingRules` (known and unknown connector).

### NS-02 - Medium - Spoofable client address

- **Where:** `backend/tms-api/src/main/resources/application-prod.yml:18`
  (`server.forward-headers-strategy: framework`).
- **Exploit:** with `FRAMEWORK`, Spring's `ForwardedHeaderFilter` makes `getRemoteAddr()` the **leftmost**
  `X-Forwarded-For` value - the one the caller writes (Spring 7.0.8 verified to read the header). Every
  per-address brake of the anonymous routes (tracking link and survey: requests and misses per address;
  widget lookup: lookups and misses per address; password reset) is bypassed by sending a fresh
  `X-Forwarded-For` per request. Pre-existing setting, made load-bearing by the new anonymous routes. The
  per-order widget lockout and per-key/per-token windows still held.
- **Fix:** `forward-headers-strategy: native` - Tomcat's `RemoteIpValve` walks the header from the right and
  stops at the first address that is not a trusted proxy.
- **Deployment note:** trusted proxies are Spring Boot's default private ranges (10/8, 172.16/12, 192.168/16,
  100.64/10, 127/8, 169.254/16, fc00::/7, fe80::/10). If the platform's edge connects from outside them, set
  `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` (regex). Verify after deploy that two clients behind the edge get
  distinct addresses in the rate limiter (otherwise all anonymous callers share one bucket).
- **Test:** `ForwardedHeadersStrategyTest` (prod profile must be `native`).

### NS-03 - Medium - Portal positions under a telematics feed's name

- **Where:** `planning/application/PortalPositionService.java:115-128` (`providerOf`).
- **Exploit:** `source` accepted any slug, so a carrier user on an `IN_TRANSIT` trip could post as `geotab`,
  `wialon` or `gps-webhook`. Sampling and staleness are per (trip, provider): fabricated points at "now"
  make the company's real feed arrive `STALE`/`THINNED`, replacing the real track on the live map, shipment
  tracking, delay risk and ETA. Rotating slugs (`a1`, `a2`, ...) also escaped the sampling floor (up to 200
  rows per request, unthrottled).
- **Fix:** only `PORTAL_WEB` (default) and `ANDROID_APP` are accepted; anything else is `400`. Contract
  `docs/integrations/CARRIER_APP_API_V1.md` updated (the web portal and the documented app send only these).
- **Test:** `PortalPositionServiceTest.sourceMapsToTheProvider`.

### NS-04 - High - Pixel bomb in the AI document reader

- **Where:** `intelligence/application/documents/DocumentFile.java:100` (`ImageIO.read` with no dimension
  check; `OutOfMemoryError` is not caught at `:101`); reached from `DocumentReader.java:70` **before** the AI
  availability check at `:73`.
- **Exploit:** any user with `intelligence.copilot:read` (VIEWER has it) posts
  `/api/v1/intelligence/documents/extract` with a few-KB PNG declaring 30000 x 30000 pixels. It passes the
  10 MB and magic-byte checks; `ImageIO.read` allocates gigabytes and the JVM serving every tenant fails.
  Works on a default installation with AI off.
- **Fix:** `DocumentFile.decodeBounded` reads the header first, refuses above 60 MP or a 16000 px edge
  (`400`), and decodes subsampled so the raster is never much larger than the 2576 px it is scaled to. The two
  AI upload controllers also refuse on the declared part size before `getBytes()`.
- **Test:** `DocumentFileBoundsTest` (bomb refused; an honest 6000 px photo still reduced).

### NS-05 - Medium - Workbook decompression / shape bomb

- **Where:** `orders/application/imports/OrderImportParser.java:76,82,101` (and the same pattern in
  `shared/imports/ImportGrid.java:49,55,74`), reached by the new `/intelligence/intake/file` endpoint and the
  existing imports.
- **Exploit:** a 2 MB `.xlsx` within POI's default 100:1 inflation, with hundreds of thousands of `<row>`
  elements each holding one cell at column XFD, becomes a DOM plus a dense 16384-entry list per row: tens of
  GB, uncaught `OutOfMemoryError`. Needs `copilot:read` + `orders.order:manage` (or any import permission).
- **Fix:** `ImportGrid` caps the inflated size of any workbook part at 24 MB (`ZipSecureFile.setMaxEntrySize`,
  the only POI reader in the codebase), reads at most 20000 rows (trailing formatted-but-empty rows ignored,
  content beyond refuses the file) and 200 columns; `OrderImportParser` uses the same bounds.
- **Residual (L-30):** POI still builds a DOM for parts up to 24 MB; a streaming (SAX) reader would remove it.
- **Test:** `OrderImportParserTest.workbookShapeIsBounded`; import integration tests re-run green.

### NS-06 - Medium - AI budget bypass (carrier scope, concurrency)

- **Where:** `intelligence/application/AiAssistant.java:161-163` (`requireBudget`),
  `intelligence/infrastructure/JdbcAiUsageLedger.java:17-21`, V83 `p_carrier_scope` on `tms.ai_usage`.
- **Exploit 1 (carrier):** in a carrier transaction RLS shows only that carrier's rows, so the budget check
  counted one carrier's spend against the company ceiling. After the office spent the day's budget a driver
  could still call the model; each carrier got the whole budget again (company spend up to (1 + C) x budget),
  and a looping driver account could spend the office's day (429 for the shipper's copilot, intake and Ask).
- **Exploit 2 (race):** the ledger row is written after the provider answers and nothing was reserved, so 50
  concurrent `/intelligence/ask` questions all passed a budget with room for one (up to ~20x overshoot).
- **Fix:** for a carrier-scoped caller the company total is summed on a connection of its own bound to the
  company and no carrier (one aggregate, `REQUIRES_NEW`, read-only); the carrier is additionally held to 25%
  of the budget (`AiAssistant.CARRIER_SHARE_PERCENT`). Each call reserves `maxOutputTokens + 8000` before the
  check and releases it after metering. The reservation is per instance (L-31).
- **Tests:** `AiAssistantTest.inFlightCallsReserveTheBudget`, `AiAssistantTest.carrierHasItsOwnShare`,
  `AiIntakeAndDriverAssistIntegrationTest.carrierSeesTheCompanyBudget` (Docker, real RLS).

### NS-07 - Medium - Stored credential delivered to a new endpoint

- **Where:** `tracking/application/GpsConnectionService.java:150,172` (`update`);
  `integration/connector/application/OrderConnectorService.java:158` (`update` -> `apply`).
- **Exploit:** credentials are write-only, but `update` accepted a new `endpointUrl` / `odooBaseUrl` without
  them. A user with `integration.client:manage` (insider or compromised account) re-points a colleague's
  Wialon connection or Odoo connector to `https://attacker.example` and clicks «Probar conexión» (or waits
  for the poll): the Wialon `token/login` or Odoo `execute_kw` carries the real token / API key there. A
  blank `endpointUrl` also silently moved a reseller Wialon host back to Gurtam's. Geotab was protected by its
  host allow-list.
- **Fix:** changing the endpoint of a connection that holds a credential requires the secret (`token` /
  `password` / API key) in the same request, else `400`; the audit detail now records `endpointChanged`.
- **Tests:** `GpsProviderIntegrationTest.crudTenantIsolationAndSecrets`, `OrderConnectorIntegrationTest.odooPull`.

### NS-08 - Medium - Unbounded answers from tenant-chosen servers

- **Where:** `tracking/infrastructure/GpsHttp.java:60`, `integration/connector/infrastructure/JsonRpcOdooGateway.java:137`
  (`BodyHandlers.ofString`).
- **Exploit:** a tenant points Wialon or Odoo at a public server it controls (passes the private-network
  policy). That server answers gigabytes (read whole into a `String` on the shared heap) or sends headers at
  once and drips the body: `HttpRequest.timeout` stops at the headers, so the scheduled poller serving every
  tenant stalls.
- **Fix:** `shared/io/BoundedHttp.sendForString` reads at most 16 MB within twice the request timeout, body
  included; used by both clients.
- **Test:** `BoundedHttpTest` (small, huge, drip).

### NS-09 - Low - Connector secret in `toString`

- **Where:** `integration/connector/application/OrderConnectorRequest.java:20-38`.
- **Exploit:** Spring MVC logs the bound body at DEBUG; the record's default `toString` printed the Shopify /
  WooCommerce secret or Odoo API key.
- **Fix / test:** redacted `toString`; `OrderConnectorRequestTest`.

---

## Low findings (not fixed in this pass)

Accepted risks carry a justification; the rest are recommended follow-ups.

| ID | Severity | Where | Finding | Disposition |
|---|---|---|---|---|
| L-01 | Low | `integration/connector/application/CommerceWebhookService.java:81-98` | 404 (unknown) vs 401 (bad signature) and the unsigned WooCommerce `PING` reveal that a connector id exists. | Accepted: ids are random UUIDs known only to the shop; nothing is written before the HMAC. |
| L-02 | Low | same | Shopify/WooCommerce signatures carry no timestamp, so a captured delivery can be replayed. | Accepted: platform scheme; replays are deduplicated on (connector, topic, external id, payload hash) and an older `updated_at` is ignored as stale. |
| L-03 | Low | `orders/api/TrackingWidgetRateLimiter.java`, `orders/infrastructure/TrackingWidgetDirectory.java` | Random well-formed widget keys fill the per-key window table (bounded; new keys refused when full of live ones) and each CORS preflight with an unknown key is one DB lookup (cached 30 s, not rate limited). | Follow-up: shape-check + negative cache already bound it; consider a per-address preflight limit. |
| L-04 | Low | `orders/application/TrackingWidgetLookupProcessor.java` | Statistical guessing across many orders: 1/10000 per try, 120 lookups/min per key. With sequential order numbers a distributed attacker could open roughly a dozen minimal tracking views per day per widget. | Accepted per ADR-029 addendum 2 (minimal projection, per-order lockout 5 misses / 24 h). |
| L-05 | Low | `orders/api/PublicTrackingController.java:97` | `@Valid` runs before the rate limiter, so malformed survey bodies are not throttled. | Accepted: validation only, no DB work; body now bounded (NS-01). |
| L-06 | Info | `frontend/tms-web/src/pages/public/TrackingWidgetPage.tsx:158` | `postMessage(..., "*")` with the widget height. | Accepted: carries only a number. |
| L-07 | Low | `tracking/infrastructure/WialonGpsClient.java:185`, `GeotabGpsClient.java:156` | Endpoint policy re-checked only when a session opens; Wialon sessions live as long as polling continues. | Follow-up: call `policy.require` in `WialonGpsClient.call()`. https + TLS verification limit DNS rebinding today. |
| L-08 | Low | `GpsEndpointPolicy`, `integration/application/WebhookTargetPolicy` | Check-then-connect: the JDK resolves the host again after the policy check. | Accepted (documented in `WebhookTargetPolicy`); egress proxy or pinned resolver would close it. |
| L-09 | Low | `WebhookTargetPolicy.isPrivate`, `GpsEndpointPolicy.isInternal:137` | Blocklist misses NAT64 `64:ff9b::/96`, 6to4 `2002::/16` wrapping private v4, IPv4-compatible `::a.b.c.d`, `198.18.0.0/15`, `192.0.0.0/24`, `240.0.0.0/4`; `WebhookTargetPolicy` also misses `0.0.0.0/8`. | Follow-up: one shared `PrivateNetworkPolicy`. |
| L-10 | Low | `integration/application/WebhookSecretVault.java:79-82` | The hint stores the last 4 characters of a user-chosen secret (minimum 8): half of a short WooCommerce secret. | Follow-up: no hint under 24 characters, or a fingerprint. |
| L-11 | Low | `notification/api/PortalDeviceController.java:70`, `notification/application/PushDeviceService.java:51`, `WebhookSecretVault.NewSecret`, `WebhookProperties` | Records holding an FCM token or the master webhook key have default `toString`. | Follow-up: redact as done for NS-09. |
| L-12 | Low | `WebhookSecretCipher` | AES-GCM without AAD: someone with DB write access (not the key) can move a sealed credential between rows/tenants. | Follow-up: AAD = table:id:company_id with lazy re-seal. |
| L-13 | Low | `JsonRpcOdooGateway.java:139,160` | Exception and Odoo error text (300 chars) is stored in `last_poll_error` and shown to the tenant. | Follow-up: report class + JSON-RPC error name only (turns any policy bypass into readable SSRF). |
| L-14 | Info | `shared/geocoding/GeocodingConfig.java:39` | Nominatim client follows redirects. | Accepted: operator URL, no secret sent; switch to `NEVER` for consistency. |
| L-15 | Low | `shared/storage/EvidenceContentSniffer.java:69-87` | Video sniffing accepts any `ftyp` brand and atom names at bytes 4-7. | Accepted for now: stored/served as `video/*`, `attachment`, `nosniff`. Tighten brands and box size. |
| L-16 | Low | `planning/application/DocumentEvidenceStore.java:41-53` | Chat / load-check "photos" are checked by declared type only and the allow-list includes PDF. | Follow-up: sniff JPEG/PNG/WebP for portal photos. Served as `attachment`, so no XSS. |
| L-17 | Low | `notification/application/PushDeviceService.java:90-98` | A user of the same carrier who knows another driver's FCM token can re-register it as their own. | Accepted: token never returned or logged; cross-carrier is blocked by RLS (409). |
| L-18 | Low | portal writes, AI endpoints | No per-user rate limit on chat, positions, proposals, classify-problem, Ask. | Follow-up; NS-06 now bounds AI spend per company and per carrier. |
| L-19 | Low | `db/migration/V89__harden_postgis_public_exposure.sql:56-66` | On hosted Supabase a non-owner `REVOKE` emits a WARNING, not 42501, so the block logs "revoked" while `anon` may keep `EXECUTE` on `public.st_estimatedextent` (planner bounding boxes). | Follow-up: verify with `has_function_privilege('anon', ..., 'EXECUTE')` after deploy; revoke as `supabase_admin`. Update deploy checklist D2. |
| L-20 | Low | `V82__...sql:306,314-316` | `tms_app` holds UPDATE on every column of `location_position_proposal`, and the carrier policy allows UPDATE of its own proposals. | Follow-up (V93+): column grant on the four review columns + restrictive "no carrier update" policy. Java writes only those columns. |
| L-21 | Low | `V80__...sql:303-306` | Carrier-session INSERT into `customer_notification` is bounded by the tenant policy only. | Follow-up: restrictive INSERT policy tying `trip_id` to a visible trip. |
| L-22 | Low | `V82__...sql:127-136` | `trip_message.author_side` is not bound to the session side in RLS. | Follow-up: restrictive INSERT/UPDATE policies on `author_side`; Java derives it correctly today. |
| L-23 | Low | `V83__...sql:19`, `V82__...sql:170-171` | Single-column FKs (`ai_usage.carrier_id`, `trip_load_check.trip_exception_id`) allow cross-tenant links on an office-path bug. | Follow-up: composite FKs with `company_id`. |
| L-24 | Low | `V88__...sql:47` | `push_device.registration_token` stored in plain text; readable by every office session and by the carrier's own sessions. | Follow-up: seal with the V35 key, or a column grant read only by the worker. |
| L-25 | Low | `intelligence/application/documents/DocumentFile.java:54-56` | A 10 MB PDF is sent whole: one call can cost more than the day's budget (checked only before the call). | Follow-up: page count or token-count preflight. The NS-06 reservation does not cover it. |
| L-26 | Low | `intelligence/infrastructure/AnthropicAiAssistAdapter.java:118-123,158-160` | Timeouts/transport failures are metered as 0 tokens though the provider may bill (with one retry). | Follow-up: meter a conservative estimate; `maxRetries(0)` for large inputs. |
| L-27 | Low | `ask/FleetDocumentExpiriesTool.java:85`, `copilot/BriefingNarrator.java:106` | Vehicle plates / driver codes (`subjectCode`) go to the model, against ADR-035 section 5 ("no plates"). | Follow-up: ordinal labels in the prompt, or amend the ADR. |
| L-28 | Info | `tracking/infrastructure/GpsProviderConnectionRepository.findWebhookTargetById` | The pre-tenant GPS webhook lookup loads the whole entity on the owner connection (the other three pre-tenant lookups return ids/flags only). | Accepted: the secret is needed for the HMAC, which is checked before anything else. |
| L-29 | Info | `TripMessageService.send`, `TripLoadCheckService.portalSubmit`, `LocationProposalService.portalPropose` | Reusing an `Idempotency-Key` across two trips hits a unique constraint and answers 500 instead of 409. | Not a security issue; follow-up. |
| L-30 | Low | `shared/imports/ImportGrid.java` | Residual of NS-05: POI DOM for parts up to 24 MB (hundreds of MB of heap worst case). | Follow-up: streaming `XSSFReader`. |
| L-31 | Low | `intelligence/application/AiAssistant.java` | NS-06 reservations are per instance; N replicas can each admit one reservation's overshoot. | Accepted for the current single-instance deployment; a `pg_advisory_xact_lock` reservation would make it global. |

Informational: `tms.location.contact_email` / `contact_phone` (V75/V86) are readable at the database level by
carrier sessions, because master data carries no carrier policy by ADR-018 section 2; only Java narrows them.
Worth stating in ADR-018 now that the table holds contact data.

---

## Verified (no finding)

- **Filter chains.** `GpsWebhookSecurityConfig` (`/integration/v1/gps/**`) and
  `OrderConnectorWebhookSecurityConfig` (`/integration/v1/connectors/*/shopify|woocommerce`) share
  `HIGHEST_PRECEDENCE` but have disjoint matchers; neither overlaps a partner route; `/integration/**` falls to
  the partner chain; the public area permits exactly three method+path pairs and answers 404 for everything
  else. No new `permitAll` on the user chain other than `POST /auth/password-reset` (ADR-031, 202 for every
  address, background send, per-address and per-email limits).
- **GPS webhook:** body bounded (1 MB) before lookup; HMAC-SHA-256 over `t.body`, constant-time compare,
  5-minute replay window, duplicates idempotent on (trip, provider, occurred_at); identical 401 for every
  refusal; tenant from the connection, suspension and commercial filters after authentication.
- **Shop webhooks:** HMAC over the raw bytes, constant-time compare on decoded bytes, checked before any read
  or write; suspension/commercial gates via `OrderConnectorRuntime.requireOperational`; work runs as the
  connector's integration credential under RLS.
- **Tracking widget:** origin check uses `ancestorOrigins` / referrer, an unidentifiable framer sends `"null"`
  and is refused; CORS for the lookup is the key's origin list, POST only, no credentials; constant response
  floor; per-order lockout; same 404 for every refusal; tenant bound before any order read.
- **AI:** all Ask tools are read-only, take no ids, run with the server-side `CompanyScope`, and re-check the
  caller's permission outside the model; model output never writes (intake drafts go through `POST /orders`
  after `confirmDialog`); `AiMarkdown` renders without HTML, links or images; untrusted text is delimited as
  data; uploads are typed by magic bytes; every new endpoint has `@PreAuthorize`; the ledger is append-only
  with company and carrier from the server.
- **Outbound:** redirects `NEVER` for GPS, Odoo, OSRM, WhatsApp, Twilio, MailHub, FCM; Geotab federation
  redirects re-validated against the `geotab.com` allow-list; https required by default; connect/request
  timeouts everywhere; secrets in bodies or headers, never in URLs; no body logging; configuration records
  redact keys.
- **Secrets at rest:** AES-256-GCM, random 96-bit IV, key >= 32 chars required (no plaintext fallback, 503
  when unset); views carry only `configured` flags and hints; the generic webhook secret is shown once.
- **Carrier portal:** every new endpoint is `@PreAuthorize`d and goes through `PortalTripService.visibleTrip`
  (carrier + company + dispatched, one 404); stops, messages, photos, devices are matched within the trip;
  receipts keyed per (company, app user, key); storage keys are generated (`company/yyyy/mm/uuid.ext`), user
  filenames only in RFC 5987 `Content-Disposition: attachment`; no `dangerouslySetInnerHTML` in the frontend.
- **Migrations V77-V89:** every new table has RLS enabled (not forced, by ADR-005 design) and a tenant policy
  with USING and WITH CHECK; carrier-reachable tables (`trip_message`, `trip_load_check(_line)`,
  `location_position_proposal`, `tracking_position`, `push_device`, `trip_exception_evidence`, `ai_usage`)
  carry a restrictive carrier policy; append-only tables have UPDATE/DELETE revoked; no `SECURITY DEFINER`,
  no grant to `anon`/`authenticated`/`PUBLIC`. Guard: `SchemaExposureIntegrationTest.everyCompanyColumnIsPoliced`
  is structural; the carrier-policy assertions are hand lists (a new table without a carrier policy would
  not be caught - follow-up).

## Tests run (Docker available; Testcontainers PostgreSQL)

- Guard suite: `MigrationConventionTest` 14, `ModuleBoundaryTest` 7, `LayeringTest` 7,
  `TenantScopedRepositoryTest` 2, `SecretExposureTest` 1, `TenantSuspensionCoverageTest` 4,
  `EndpointContractTest` 3, `ApiSecurityTest` 28, `PublicTrackingSecurityTest` 12, `CrossTenantAttackTest` 15,
  `SchemaExposureIntegrationTest` 13 - all green.
- Focused: `BoundedBodyFilterTest`, `ForwardedHeadersStrategyTest`, `TrackingWidgetSecurityTest`,
  `PortalPositionServiceTest`, `DocumentFileBoundsTest`, `DocumentReaderTest`, `OrderImportParserTest`,
  `ImportGridMapperTest`, `AiAssistantTest`, `AskTmsServiceTest`, `MeteredStopSequenceAdvisorTest`,
  `BoundedHttpTest`, `WialonGpsClientTest`, `GeotabGpsClientTest`, `JsonRpcOdooGatewayTest`,
  `OrderConnectorRequestTest`, and the integration tests `AiIntakeAndDriverAssistIntegrationTest`,
  `GpsProviderIntegrationTest`, `OrderConnectorIntegrationTest`, `TrackingWidgetIntegrationTest`,
  `LiveFleetIntegrationTest`, `DocumentIntelligenceApiIntegrationTest`, `AskTmsApiIntegrationTest`,
  `IntelligenceApiIntegrationTest`, `OrderImportApiIntegrationTest`, `RouteStopOptimizationApiIntegrationTest`,
  `PublicTrackingRateLimiterTest`, `CarrierImportApiIntegrationTest`, `VehicleImportApiIntegrationTest`,
  `LocationImportApiIntegrationTest`, `ImportValuesTest` - all green.
- Not run: the full backend suite and the frontend tests (no frontend code changed).
