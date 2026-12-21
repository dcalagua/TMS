# TMS by EBIM - Repository Instructions

## Product

This repository is TMS by EBIM. TMS is independent from EWM by EBIM and must integrate later only through APIs/events/contracts, never by sharing internal tables.

## Stack

- Database/platform: Supabase/PostgreSQL, PostGIS, RLS, Supabase Auth where applicable.
- Backend: Java 21 + Spring Boot.
- Frontend: React + TypeScript + MUI (see ADR-008).

## Mandatory architecture

Business operations flow through:

    React -> Spring Boot -> PostgreSQL/Supabase

Direct frontend Supabase usage is limited to explicitly approved cases; V1 uses it for authentication only.

## Ownership

Supabase owns platform capabilities: PostgreSQL, PostGIS, Auth, RLS defense in depth, later Storage/Realtime when justified.

Java owns business rules: authorization, tenancy, masters, orders, planning, capacity, concurrency, integrations, jobs, audit use cases and future optimization.

Flyway is the canonical owner of application schema migrations. Do not duplicate application DDL in Supabase migrations.

## Review flow

For every functional module inspect and validate:

    UI -> API client -> Controller -> Service/Use Case -> Repository -> DB -> Security -> Tests

Include RPC/Edge Function explicitly if one is ever introduced.

## Git safety

Never run destructive Git commands. Never force push. Never push unless a human explicitly requests it. Do not stage the overnight pack.

## Database safety

Never mutate a shared/remote database without explicit human authorization. Tests use Testcontainers or disposable local infrastructure. Applied migrations are immutable.

## Security

Do not trust frontend hiding as authorization. Validate Supabase JWT in Spring Security. Resolve App User and Membership server-side. Enforce organization/company ownership in services and repository queries. Use RLS as defense in depth, not as a substitute for backend authorization.

Never print secrets or read real `.env` secret files. Use `.env.example` with placeholders.

## Frontend style

Use MUI as the visual base (ADR-008). Route confirmations and critical feedback through
`confirmDialog` / `promptDialog` (the confirmation with a reason) in `src/lib/ui.tsx` - screens never build their own.
Build reusable enterprise components and responsive dense screens; prefer drawers and side
panels over large modals. Do not reintroduce Bootstrap, SweetAlert2, Tailwind or Ant because a
historical report mentions them.

## Scale target

Design sensibly for 10,000+ orders/day, 100-300 vehicles, multiple companies/warehouses and concurrent users without premature distributed-system complexity.

## Product principle

Simple now + correctly separable + scalable later.

## Repository layout

    frontend/tms-web      React + TypeScript + Vite + MUI
    backend/tms-api       Java 21 + Spring Boot + Flyway (canonical application DDL)
    supabase              Local Supabase platform config; no duplicate application DDL
    docs                  Architecture, ADRs, database, security, overnight reports
    openapi               The backend's OpenAPI contract, versioned (tms-api.json); the frontend's types come from it
    scripts               Local developer/CI helper scripts

## Product roadmap

- `docs/roadmap/ROADMAP.md` - the product roadmap (in Spanish, for the business owner): where the TMS
  stands today, what blocks production (H0), the next 4-6 weeks (H1), the next quarter (H2), vision,
  explicit out-of-scope items (no issuing of electronic documents, no moving money) and the EWM <-> TMS
  dependency table shared verbatim with the EWM roadmap. Supersedes `docs/product/ROADMAP_NEXT.md` as
  the roadmap. Code and ADRs stay in English.

## Architecture references

Authoritative documents live under `docs/architecture/`:

- `TMS_ARCHITECTURE_V1.md` - the V1 architecture of record.
- `OWNERSHIP_MATRIX.md` - per-concern ownership between React, Java and Supabase.
- `ADR-001-layered-architecture.md` - React -> Spring Boot -> PostgreSQL decision.
- `ADR-002-migration-ownership-flyway.md` - Flyway as the single application-schema migration owner.
- `ADR-003-multitenancy-company-scope.md` - Organization/Company tenancy and Company scoping.
- `ADR-004-application-schema-and-database-exposure.md` - application objects live in the
  `tms` schema; the Supabase Data API does not see them; RLS is enabled with no policies.
- `ADR-005-tenant-rls-runtime-role.md` - business tables are filtered by the tenant of the
  current transaction for the non-owner `tms_app` role, so a query missing its company
  predicate stops being a cross-tenant leak. Supersedes ADR-004's "no policies" for business
  tables only.
- `ADR-006-evidence-object-storage-port.md` - proof-of-delivery artefacts go to a private object
  store behind `EvidenceStoragePort`, never into a column and never behind a public URL. Disabled
  by default; a local-volume implementation ships for deployments that want it, and Supabase
  Storage becomes one more implementation with no change to any caller.
- `ADR-011-stop-eta-and-geofence-observation.md` - a stop's arrival estimate is computed from the
  routing port, the service time and the window, stamped with the provenance of its weakest leg,
  and absent wherever a leg could not be measured. Geofences inform and move no lifecycle;
  automatic arrival detection stays deferred. Supersedes in part V27's refusal of per-stop planned
  times.
- `ADR-007-tracking-provider-port.md` - vehicle tracking is a normalised contract behind two ports
  (`TrackingIntakePort` for feeds that push, `TrackingProviderPort` for those that poll), with no
  vendor adapter in V1. Positions inform people and never move a lifecycle, so losing them costs a
  map and no business fact. Its 2026-11-30 addendum (V85) adds the Geotab and Wialon adapters
  (fleet-shaped `GpsProviderClient`, polled per company connection, SKIP LOCKED, circuit breaker) and
  the signed generic GPS webhook `POST /integration/v1/gps/{connectionId}/positions`.
- `ADR-008-frontend-design-system-mui.md` - MUI is the frontend design system of record. The
  earlier Bootstrap + SweetAlert2 rule is withdrawn; the frontend has carried neither dependency
  for some time and 91 source files import MUI.
- `ADR-010-routing-provider-port.md` - distance and travel time behind `RoutingPort`, with a
  company-scoped cache and a local geodesic estimator that is the whole of routing when no vendor
  is configured. No vendor adapter, following ADR-007. Routing never fails a decision, and an
  estimate stays visibly an estimate even after it has been cached.
- `ADR-009-order-execution-lifecycle.md` - the order lifecycle carries the execution states
  (`IN_EXECUTION`, `DELIVERED`, `PARTIALLY_DELIVERED`, `DELIVERY_FAILED`) beside the derived
  `OrderFulfillmentStatus`, which is unchanged. Its status is recomputed from the delivery rows in
  the same transaction as every change to them, so the two cannot drift; a failed delivery becomes
  reopenable for a second attempt.
- `ADR-012-masteradmin-platform-provisioning.md` - EBIM MasterAdmin creates tenants through
  `/internal/platform-provisioning` (GENERIC contract v1): its own security chain, ES256 public key,
  off by default, one transaction, administrator PREPROVISIONED (no Auth account is created).
  Contract: `docs/platform-provisioning/MASTERADMIN_GENERIC_CONTRACT.md`.
- `ADR-013-dispatch-source-and-external-dispatch-confirmation.md` - per-company dispatch mode
  (`MANUAL` default, `EXTERNAL_REQUIRED`, `HYBRID`); a warehouse system's dispatch (SLS) is stored
  whole, reconciled against the plan without overwriting it, and dispatches the trip only as the
  mode allows, attributed to its credential; override is `planning.trip:dispatch-override`. No
  warehouse state enters `TripStatus`. Implemented with V52/V53.
  Contract: `docs/integrations/WAREHOUSE_EXECUTION_V1.md`.
- `ADR-014-scheduling-and-release-for-planning.md` - `READY_FOR_PLANNING` is "released";
  `service_date` is the scheduled dispatch date; eligibility (`ELIGIBLE`/`WARNING`/`BLOCKED`) is
  derived from route resolution, destination and route frequencies, lead time and cutoff, and holds
  (a separate table). No new order state, no scheduler, no PlanningBatch. An origin with no active
  route is `NOT_CONFIGURED` (informative, never blocking). Implemented with V54.
- `ADR-018-carrier-document-delivery-tracking.md` - carrier portal and document delivery tracking.
  A carrier user is a membership with `carrier_id` holding only `CARRIER` roles (`CARRIER_OPERATOR`);
  they see the trips assigned to their carrier once the warehouse dispatch (ADR-013) arrives, in
  Java and through restrictive RLS policies keyed on `tms.current_carrier_id()`. Each document on a
  trip is tracked `PENDING` -> `DELIVERED` (photo mandatory) / `REJECTED` / `NOT_DELIVERED` (reason),
  every portal write carries an `Idempotency-Key`, and the office confirms the signed copy's return.
  Nothing moves an order or a trip. Supersedes ADR-016 and ADR-015 section 5. Implemented with V57.
  Its V70 addendum lets the carrier work its own stops from the portal - arrival, service, completion
  or failure, the delivery result with evidence, incidents - through the office's own services, with
  the source `CARRIER_PORTAL`, `tms.portal_action_receipt` for idempotency and carrier-scope RLS on the
  execution tables.
- `ADR-019-carrier-offline-capture-and-shipment-tracking.md` - the carrier portal works without
  signal: a hand-written service worker caches the shell (never `/api`), trips are kept in IndexedDB
  per user, and reports (with photos) queue in an outbox replayed with their `Idempotency-Key`.
  Plus `GET /api/v1/monitoring/shipment-tracking`: the shipments the warehouse actually dispatched,
  with stops, documents and a map; not a live fleet map. Amends ADR-018 section 7.
- `ADR-020-evidence-in-supabase-storage.md` - evidence (POD photos, carrier document photos and
  signatures) may live in a private Supabase Storage bucket (`tms-evidence`, no policies), written and
  read by the backend only with the `service_role` key, mode `SUPABASE` of `EvidenceStoragePort`.
  Same keys as the volume store, no URLs. Lifts the Storage deferral for evidence only.
  Its V88 addendum admits **video** (POD `VIDEO` evidence and `tms.trip_exception_evidence` for incidents):
  `video/mp4|webm|quicktime` **sniffed from the magic numbers** (never the declared type), its own
  limit `tms.storage.evidence.max-video-size` (30 MB, schema ceiling 100 MB; duration not enforceable
  server-side), streamed in both store modes (Supabase spools to a temp file), multipart envelope
  32 MB/64 MB. The `tms-evidence` bucket must allow the video types (operator step). Videos are not
  printed: the «Constancia de entrega» links to them.
- `ADR-039-driver-push-notifications.md` - push to drivers' phones (Android plan F5): `tms.push_device`
  (FCM registration token, sensitive - never returned or logged, idempotent on its SHA-256) behind
  `POST|DELETE /portal/devices`, and the `tms.driver_push` outbox written through
  `shared.notification.DriverPushPublisher` in a savepoint (never blocks a business change) and sent by
  a SKIP LOCKED worker that honours tenant suspension. `PushNotificationPort`: `LOG` (default) and
  `FCM` (HTTP v1, service-account JWT bearer grant with the JDK, no Firebase SDK); `UNREGISTERED`
  revokes the device. Triggers (`DriverPushTrigger`, only for trips the portal shows): warehouse
  dispatch, office chat message, stop re-sequence. Web Push for the PWA is out of scope.
  Contract: `docs/integrations/CARRIER_APP_API_V1.md` §11.
- `ADR-017-commercial-entitlements.md` - MasterAdmin pushes a versioned `ebim.entitlements/v1`
  snapshot to `/internal/platform-provisioning/tenants/{id}/entitlements` (scopes
  `tms:entitlements:write|read`); TMS stores it durably (V56) and enforces only `appActive`, from
  the local copy, through a `CommercialAccessGate` separate from RBAC. No permission is a paid
  capability; the sellable registry is empty. Mode seeded SHADOW. Numbered 017 because 013-016 are
  taken on unmerged branches. Contract: `docs/platform-provisioning/ENTITLEMENTS.md`.
- `ADR-021-operational-tenant-lifecycle.md` - MasterAdmin suspends/reactivates a tenant through
  `PUT|GET /internal/platform-provisioning/tenants/{id}/lifecycle` (`lifecycle.v1`, scopes
  `tms:lifecycle:write|read`, V58). While `SUSPENDED`, `TenantSuspensionFilter` (user and partner
  chains) refuses every company-scoped write with `423 tenant-suspended`; reads, login, `/me` and the
  MasterAdmin channel stay open; data is never touched. Separate from commercial access (D-14) and
  from RBAC. Contract: `docs/platform-provisioning/LIFECYCLE.md`.
- `ADR-022-material-physical-profile-and-load-geometry.md` - the warehouse owns a material's physical
  profile (`material_profile`, V59, written only through the integration API); an order line takes a
  snapshot of it unless the ERP sent its own block; stackable and nestable goods are planned by
  effective volume, floor area and stack height (V62), and rates may charge per loading metre (V63).
- `ADR-023-freight-accruals-and-payables.md` - freight accruals with a GL mapping, consumed on
  approval (V65), and the payable's payment status, due dates and payments (V67). TMS records what was
  paid and moves no money (D-01).
- `ADR-024-peru-tax-and-carrier-documents.md` - settlement hardening (charge codes, match basis,
  tolerances, V64) and Peruvian taxes: IGV breakdown, SPOT detraction, retention, CPE numbering,
  credit/debit notes and penalties (V66); percentages are company configuration, never code. Part 2
  superseded in part by ADR-027.
- `ADR-025-warehouse-sync-v1-1.md` - warehouse contract v1.1: material profiles, plan and POD to the
  warehouse, order cancellation both ways (each side holds or alerts, neither cancels by itself),
  reconciliation. Section 7 (dock appointments) is only proposed. Contract:
  `docs/integrations/WAREHOUSE_EXECUTION_V1.md` §7.
- `ADR-026-cost-to-serve-allocation.md` - a trip's cost allocated to its orders on a configurable
  basis, versioned, reported by customer, destination and route (V68). No margin: there is no sales
  tariff.
- `ADR-027-tax-regimes-per-country.md` - taxes of received carrier documents by the company's fiscal
  country (`company_settings.fiscal_country`, else `default_country`): Peru, Ecuador and a generic
  regime for any other country. VAT, document codes, number format, tax-id check and withholdings as a
  list (`carrier_invoice_withholding`); every rate is `tms.finance.tax.<country>.*` overridable per
  company (`settlement.tax:manage`). TMS receives and checks shape; it issues nothing to SRI/SUNAT.
  Supersedes ADR-024 part 2 where they conflict (V65-V67 rewritten in place).
- `ADR-028-logistics-documents-received-international.md` - logistics documents are **received, never
  issued**: TMS does not generate, sign, send or validate invoices or remission guides with the SRI or
  SUNAT. The catalogue is international (V69): generic `REMISSION_GUIDE` (GRE_* stay as Peruvian
  aliases), nullable fiscal columns (country, authority code, clave de acceso, transport dates, carrier,
  plate, origin) and `logistics_document_recipient`. Only shape is validated (EC: 3-3-9 number,
  49-digit clave). Amends ADR-015 decision 1. Contract: `docs/integrations/INBOUND_API_V1.md` §15.
- `ADR-029-customer-tracking-link.md` - the customer tracking link shared by WhatsApp (V74): one order
  per link, a 256-bit token stored only as its SHA-256, revocable, expiring 30 days after creation or 7
  after the order closes; read anonymously through `GET /api/v1/public/tracking/{token}` on a security
  chain of its own (`PublicTrackingSecurityConfig`, no bearer processing, one route, 404 for the rest,
  rate limited). Hash -> tenant is the only owner-connection statement; the projection runs as `tms_app`
  bound to that company. Minimal projection: no prices, addresses, driver or internal ids; the plate is
  masked or hidden per `company_settings.tracking_plate_display`. Frontend `/t/:token`.
  Addendum 2 (V86): the embeddable tracking widget - per company a public key `wk_...` with allowed
  origins (`tms.tracking_widget`, «Configuración › Widget de seguimiento»), `public/widget.js` injects an
  iframe to `/w/:widgetKey`, and `POST /api/v1/public/tracking/widget/{widgetKey}/lookup` takes the order
  number + last 4 digits of the consignee phone for a 30-minute `WIDGET` link and the same projection.
  One 404 for every refusal after a minimum response time, limits per address/key, per-order lockout
  (`tms.tracking_widget_lockout`), CORS = the key's origins, lifecycle enforced in the service.
- `ADR-030-ai-assistants-and-route-stop-sequencing.md` - AI assistants live in the `ai` module behind
  ports in `shared.reference`; only `com.ebim.tms.ai` may import the Anthropic SDK (ArchUnit). Off
  unless `tms.ai.anthropic.api-key` (`ANTHROPIC_API_KEY`) is set (`503 feature-not-configured`). First
  assistant: «Optimizar paradas» on the route master, `POST /masterdata/routes/optimize-stops`
  (`masterdata.route:manage`, writes nothing): only numbered coordinates and the `RoutingPort` matrix
  leave TMS, the answer must be a permutation (else `502 ai-unavailable`), both orders are measured;
  a shorter order is applied to the form at once and «Descartar» restores the previous one - nothing
  is saved until the planner saves the route. The Planificación assistant is not built yet.
- `ADR-031-email-through-mailhub-and-password-reset.md` - email goes through EBIM MailHub behind
  `shared.reference.TemplateEmailPort` (`tms.mailhub.*`, token `MAILHUB_TOKEN`, off without it). First
  use: «¿Olvidaste tu contraseña?» - anonymous, rate-limited `POST /api/v1/auth/password-reset`,
  `202` for every address, background lookup of `tms.app_user`, recovery link from the Supabase Auth
  admin API (`service_role`), template `restablecer-contrasena`; the link lands on `/reset-password`.
  Also the new user's invitation (amends ADR-012): «Invitar» creates and links the Supabase Auth account
  of somebody with none and sends `registro-usuario` after the commit; «Reenviar invitación»
  (`POST /admin/users/{id}/resend-invitation`) sends it again. People who already have an account get
  no email.
- `ADR-032-customer-notifications.md` - messages to the final customer (V80): per-company, per-event
  policies (`tms.customer_notification_policy`, sparse = off; channel WHATSAPP/SMS, recipient rule,
  Spanish template with `{{placeholders}}`), queued by planning through
  `shared.notification.CustomerNotificationPublisher` in the business transaction (JDBC, inside a
  savepoint - never fails the fact) into `tms.customer_notification` (outbox + history), sent by a
  `SKIP LOCKED` worker through `CustomerMessagingPort` (`LOG` default - records as sent, nothing leaves;
  `WHATSAPP_CLOUD`; `TWILIO`), with retries, and held while the tenant is suspended (ADR-021) or
  commercially withdrawn (ADR-017). The tracking link is issued at send time
  (`tracking_link.issued_for = CUSTOMER_NOTIFICATION`), so the token exists only in the message.
  Events: dispatched, ETA moved past a threshold, driver nearby (previous stop resolved), arrived,
  delivered / partial / failed. Its ADR-029 addendum adds the one anonymous write,
  `POST /api/v1/public/tracking/{token}/survey` (`tms.delivery_survey`, one per order, immutable).
  V86 addendum: EMAIL channel through MailHub (`TemplateEmailPort`, templates `tms-aviso-*`, provider
  `tms.customer-notifications.email-provider` LOG|MAILHUB), `contact_email` on the location and the order
  contact, several channels per policy (`channels`, one outbox row each), and the WhatsApp template pack
  (`docs/integrations/whatsapp-templates/`, `WhatsAppTemplatePack` fixes names and parameter order).
- `ADR-034-route-sequence-optimization.md` - route sequence optimisation (VRPTW) behind the
  `RouteSequenceOptimizer` port, implemented on jsprit (pure Java, chosen over OR-Tools' native
  library). Distances from `RoutingPort` (ADR-010), so it improves by itself with a road provider;
  windows hard then relaxed (planned late, counted late), capacity per ADR-022, shift hard; seeded and
  iteration-bounded (`tms.planning.optimization.*`, 10 s ceiling). Single trip:
  `POST /planning/trips/{id}/sequence-optimization` (+ `/preview`, `/apply` with version check), never
  worse than the current order; multi-vehicle: engine `OPTIMIZED_VRP_V1`, compared via
  `GET /planning/runs/{id}/auto-plan/comparison`. Proposes, a human applies, only before dispatch;
  V78 records `trip.sequence_source` and km before/after. Amends ADR-013 §9 (stop order may change on
  a committed plan, announced as `SHIPMENT_CHANGED`).
  Scale addendum (2026-11-30): a large day is never planned without distances (`matrix-limit` 250 000
  legs, beyond it the geodesic estimate marked FALLBACK; bulk cache path; no table touched without a
  road provider), jsprit tuned for size (fast regret, spatial filter), days from 300 stops split into
  zones solved in parallel (each search single-threaded and seeded - jsprit `THREADS>1` is not
  deterministic), ceiling scaled with size (max 30 s), and **multi-depot** (`PlanningInput.vehicleOrigins`,
  per-vehicle start). 800 stops / 40 trucks: 16-21 s, -70 % km vs `HEURISTIC_V1`, fits in 768 MB. Benchmark: `VrpScaleBenchmarkTest`.
- `ADR-040-fleet-sizing-simulator.md` - «Simulador de flota»: `POST /planning/runs/{id}/fleet-simulation`
  plans the run's day with `OPTIMIZED_VRP_V1` under up to 8 scenarios (current fleet as baseline, fleet
  size N with flagged copies of a real truck, vehicle mix, windows +N min, second depot) and measures each
  with one ruler: trips, km, hours, utilisation, late/unplanned, cost (`ProposalPricer`, never partial),
  CO2 (V73, no factor no figure), deltas vs today and a recommendation. Synchronous with a hard cap
  (`tms.planning.fleet-simulation.*`, 60 s), writes nothing, no new permission (preview's authorities).
- `ADR-041-cash-on-delivery-driver-scorecard-and-pod-pdf.md` - Drivin parity II (V93). **Cash on delivery,
  record only (D-01)**: an order's terms in `tms.order_cash_on_delivery` (orders; office
  `PUT /orders/{id}/cash-on-delivery` or the ERP's `cashOnDelivery` block, currency never converted, methods
  CASH/TRANSFER/YAPE_PLIN/CHECK/CREDIT); the driver's payments in the append-only `tms.cod_collection`
  (planning; with the portal delivery in one request or `POST /portal/.../orders/{id}/collections`, portal
  action `COD_COLLECT` + `Idempotency-Key`, only after DELIVERED/PARTIAL, never above the terms, voucher photo
  in the evidence store; office corrections are signed ADJUSTMENT rows with a reason); the driver's cash
  hand-over `tms.cod_handover` per trip and currency with **four eyes** (V67's rule, service + CHECK);
  «Cobranza en ruta» `/cash-on-delivery` report, detail and CSV/Excel export. Carrier-scope RLS on all three.
  **Driver scorecard** `/reporting/driver-scorecard` (on time, in window, outcomes and failure reasons, load
  discrepancies, POD completeness, survey, km planned vs driven from positions, COD differences; score and
  rank). **Delivery receipt PDF** with Apache PDFBox, confined to `shared.pdf` (ArchUnit), public
  `GET /public/tracking/{token}/proof-of-delivery` (ADR-029 addendum 3) and `{{constancia}}`/`{{cobro}}`/
  `{{monto_cobrado}}` in «Entregado» (ADR-032 addendum 2). No new permission (portal.delivery:report,
  settlement.invoice:read, settlement.payment:record|confirm, orders.order:manage, monitoring.transport:read).
- `ADR-042-order-types-and-origin-shipment-numbering.md` - numbering closer to its owner (V94, amends V34
  section 3): **order types** (`tms.order_type`, «Maestros › Tipos de pedido») - the ERP's `orderType` code
  picks the order prefix (`PV-`, `TR-`, `DV-`), unknown/inactive refused (400), none keeps the company
  prefix, digits stay the installation-wide sequence; **per-origin shipment numbering**
  (`tms.origin_shipment_numbering`, planning) - an origin's own prefix and counter (`UPDATE ... RETURNING`
  under the row lock), unique per company and never the company prefix, edited from «Orígenes» via
  `GET|PUT /planning/origin-shipment-numbering`; `trip.shipment_number` unique per company. No new permission.
- `ADR-043-order-reschedule-and-redelivery.md` - after an order met the plan (V95; amends ADR-009 reopen,
  ADR-013 §9, ADR-014). **«Reprogramar»** `POST /orders/{id}/reschedule` (bulk `POST /orders/reschedule`,
  200/207, each order its own transaction): new `service_date` (>= today in the company zone, different) +
  reason (closed catalogue, OTHER needs a note); an order on a trip that has not left (DRAFT/CONFIRMED/
  READY_FOR_DISPATCH, no external dispatch) comes off it through planning's `OrderTripReleasePort`
  (trip lock + version bump, stop removed when empty, ETAs from there cleared, `SHIPMENT_CHANGED`
  `change=ORDER_REMOVED` when the plan was confirmed; refused on the road, or for the last order of a
  confirmed trip). Not an edit: status stays/returns to `READY_FOR_PLANNING`. History `tms.order_reschedule`
  (append-only); «Reprogramado (n)» derived (`attempts` on order rows, `rescheduled=true` on the board).
  **«Reeditar»** `POST /orders/{id}/redelivery` (+ `/redelivery-preview`): from DELIVERY_FAILED /
  PARTIALLY_DELIVERED, a NEW order `<root>-R<n>` with the pending quantity per line (V75 line results;
  partial without them refused), the unpaid COD balance, released on the new date; one live child per
  order; `ORDER_REDELIVERY_CREATED` webhook. `company_settings.redelivery_mode` `REOPEN` (default) or
  `REDELIVERY_ORDER` (reopen refused). No new permission (orders.order:manage, planning.trip:manage).
- `ADR-044-driver-identity-and-driver-started-trips.md` - driver identity and driver-started trips (V96).
  A **driver login** is a carrier membership with `driver_id` (composite FK to that carrier's driver, one
  active login per driver) holding only `DRIVER`-level roles (`CARRIER_DRIVER`: portal execution, documents,
  chat, positions, devices; **no** `portal.invoice:read`); it sees only the trips assigned to its driver,
  in Java (`PortalTripService.visibleTrip` -> `carrierTrip(company, carrier, driver, trip)`) and in RLS
  (`tms.current_driver_id()` narrows the trip's `p_carrier_scope`; every child policy defers to the trip).
  `CARRIER_OPERATOR` is unchanged. **Visibility** (amends ADR-018 §3): a trip is visible once `CONFIRMED`,
  `READY_FOR_DISPATCH`, `IN_TRANSIT` or `COMPLETED`, with or without a warehouse dispatch; the portal shows
  `phase` UPCOMING/ON_ROAD/FINISHED («Próximos»/«En ruta»/«Finalizados»). **Start:**
  `POST /api/v1/portal/trips/{id}/start` (`Idempotency-Key`, action `TRIP_START`, `portal.stop:execute`),
  only in `MANUAL`/`HYBRID` with `company_settings.driver_can_start_trip` (default true) and the REQUIRED load
  check done; the office's dispatch (`TripExecutionService.startByDriver`, `DispatchSource.DRIVER`, same
  events, alerts, customer notice, orders), readiness read from the office's view; `EXTERNAL_REQUIRED` 409
  `dispatch-requires-external-confirmation`, switch off 409 `driver-start-disabled`; first dispatch wins.
  «Nuevo viaje» push on confirm/driver change/dispatch (dedupe per trip, carrier, driver), ringing only the
  operators and the assigned driver (amends ADR-039). Contract: `docs/integrations/CARRIER_APP_API_V1.md`.
- `ADR-045-driver-stop-reordering-and-route-view.md` - the driver reorders their pending stops and sees the
  route on a map (V97; amends ADR-034 "nothing resequences by itself" - the driver is a person - and ADR-037).
  `company_settings.driver_stop_reorder` `FREE` (default) / `APPROVAL` / `DISABLED` («App del conductor»).
  `GET /portal/trips/{id}/route` (visible-trip scope, driver narrowing): stops with stamped and live ETAs
  (ADR-037's `RouteFrame`, no new math), legs from `RoutingPort`, last position, `reorder {mode, allowed,
  blockers, proposal}` and `geometry` (encoded polyline6) **only** from a road provider (`RouteGeometryPort`,
  OSRM `/route?geometries=polyline6`, same circuit breaker, small in-memory cache), else null = straight lines.
  `POST .../stop-sequence/preview` (writes nothing) and `PUT .../stop-sequence` (`{stopIds, tripVersion}`,
  `Idempotency-Key`, receipt `STOP_REORDER`, online only): only `IN_TRANSIT` (409 `stop-reorder-not-on-road`),
  a permutation of the PENDING stops (400 malformed; 409 `stop-sequence-changed` for a stale version or pending
  set), `DISABLED` 409 `stop-reorder-disabled`. FREE applies through the office's en-route path
  (`EnRouteOptimizationService.resequenceOnRoad`: versioned, audited, ETAs re-stamped, ETA-moved customer
  notice) with `sequence_source = DRIVER` and a chat message written as the driver; APPROVAL stores
  `tms.stop_sequence_proposal` (one PENDING per trip, tenant + carrier/driver RLS) for the office:
  `GET /planning/trips/{id}/stop-sequence-proposals`, `POST .../{pid}/approve` (re-validated, applied, approver
  recorded) / `reject` (reason; 409 `stop-reorder-proposal-closed`). Navigation by deep link (Google Maps,
  Waze, WhatsApp). No new permission. Contract: `docs/integrations/CARRIER_APP_API_V1.md` §2c.
- `ADR-046-collection-tasks-and-configurable-cod.md` - configurable cash on delivery and collection tasks
  (V98; amends ADR-041, owner decision D2, defects E11-E16). Two switches on `company_settings`, both off:
  `cod_collect_on_failed_delivery` (a collection on a `FAILED` delivery too; the ceiling holds and «Reeditar»
  carries only the unpaid balance) and `cod_collect_without_delivery` (**collection tasks**, `tms.collection_task`:
  a debt collected at a stop without a delivery; status OPEN/CANCELLED stored, PARTIAL/COLLECTED derived from the
  ledger), edited at `/admin/companies/current/cash-on-delivery-settings`; off -> 409 `cod-feature-disabled`. Tasks:
  office `/collection-tasks` (`settlement.invoice:read` / `settlement.payment:record`), ERP
  `POST /integration/v1/collection-tasks` (scope `integration.collection-task:write`, upsert by external
  source+reference), auto-assigned to the earliest unfinished trip stopping at the customer (on create/edit and on
  trip confirmation) or by hand; paid into the same `tms.cod_collection` ledger (`collection_task_id`, exactly one
  of order/task) from the portal (`.../stops/{s}/collection-tasks/{task}/collections`, action `COD_TASK_COLLECT`,
  stop reached) or the office. The ceiling is read as the office sees it (`CodOwnerLedger`: other trips in a
  read-only `REQUIRES_NEW` owner-view transaction, ADR-044's technique) after locking the order's terms row
  (E12/E13); supplementary hand-overs (`supplement_number`, four eyes, E11); the terms' currency fixed once
  collected and each order due once in the report (E14); payments whose delivery is no longer handed over flagged,
  derived (E15); an ERP re-send changing only `cashOnDelivery` answers `UPDATED` (E16). «Mi caja»
  `GET /api/v1/portal/cash-summary?date=` (driver: own trips; operator: the carrier's). D-01 holds. Contracts:
  `CARRIER_APP_API_V1.md` §3.3-3.5, `INBOUND_API_V1.md` §16.
- `ADR-047-trip-execution-review.md` - «Retroalimentación de viajes», phase 1 (V99).
  `planning.application.review.ExecutionReviewAnalyzer` (pure) reads a trip's GPS track and stop
  times into findings - `LONG_STOP`, `SLOW_MOVEMENT` (congestion, probably), `CUSTOMER_WAIT`, `DEPOT_DELAY`,
  `OUT_OF_SEQUENCE`, `ARRIVAL_NOT_MARKED`, `LOCATION_MISMATCH` - with a GPS quality (COMPLETE/PARTIAL/NONE);
  thresholds `tms.execution-review.*`. **Informative only (ADR-007):** never moves a lifecycle, never notifies.
  Stored in `tms.trip_execution_review` / `_finding` (replaced whole; tenant RLS; carrier sessions see nothing)
  by `ExecutionReviewJob` (completed trips, on by default) or «Recalcular»; a GET on an unreviewed or
  on-the-road trip answers a provisional review and writes nothing. Office API under
  `/planning/trips/{id}/execution-review[/recompute]` and `/planning/execution-review/findings[/export]|summary|
  locations` (`monitoring.transport:read`; recompute `planning.trip:execute`); the location report suggests a
  corrected point (median of «Llegué» presses) for a person to apply. Live map: `stoppedSince`/`stoppedMinutes`
  («Detenido N min»). Page `/reporting/execution-feedback`. Route deviation needs OSRM (phase 2).
- `ADR-048-pragmatic-hexagonal-module-layout.md` - company guidelines J-01/J-02 ("hexagonal pragmática"): four
  layers per module (`api`, `application` with `application/port`, `domain`, `infrastructure`); the application
  depends on ports, their implementations live in `infrastructure`; domain may carry `jakarta.persistence`
  mapping annotations but no Spring, Spring Data, Lombok, `api` or `infrastructure` class. All 16 modules follow it
  (`ai`, `appointments`, `audit`, `costing`, `fleet`, `iam`, `integration`, `intelligence`, `masterdata`,
  `notification`, `orders`, `planning`, `rates`, `routing`, `settlement`, `tracking`) and are held to it by
  `architecture/HexagonalLayersTest`; the domain rules hold for every module. Renames: `RoutingProviderAdapter` is
  `application.port.RoutingProviderPort`; `AnthropicStopSequenceAdvisor` is `ai.application.StopSequenceAdvisorService`
  + `ai.infrastructure.AnthropicStopSequenceModel`; settlement's `FiscalDocumentValidationPort`/`PayableExportPort`
  are in `application.port`, their adapters in `infrastructure`; sub-features sit under each layer
  (`iam.<layer>.provisioning|entitlements|lifecycle|inventory`, `integration.<layer>.connector`) and the security
  chains in `iam.api.security` / `integration.api.security` (`PlatformCaller`, `PlatformScopes` constants in
  `iam.application.provisioning`; `IntegrationAuthenticationToken` in `integration.application`; section 9). No
  J-01/J-02 debt remains; a master-data CRUD needs no ports.
- `ADR-049-frontend-types-generated-from-openapi.md` - EBIM guideline F-02 ("types are generated, never written by
  hand"): `OpenApiContractIntegrationTest` writes the served contract to `backend/tms-api/target/openapi/tms-api.json`;
  `npm run api:spec` (in `frontend/tms-web`) versions it normalised as `openapi/tms-api.json`; `npm run api:types`
  generates `frontend/tms-web/src/shared/api/api.gen.ts` (openapi-typescript, never edited); a type mirroring a record
  is an alias, `export type ZoneView = Schemas['ZoneView']` (`src/shared/api/schemas.ts`). CI fails on drift
  (`api:spec:check` after the backend `verify`, `api:check` in the frontend job). The contract was corrected first,
  in `shared.openapi`: unique schema names (`springdoc.use-fqn` + `UniqueSchemaNamesCustomizer`, 55 schemas had been
  overwritten), arguments TMS's own resolvers supply (`CompanyScope`...) kept out of parameters and multipart bodies
  with `X-Company-Id` declared, `JsonNode` as any JSON, and opt-in `@DeclaredNullability` on response records (all
  components required; `@Nullable` ones `T | null`, since TMS serialises nulls). Migration complete (ten slices):
  responses, request bodies (an unmarked record is published by Bean Validation - the rest accepts `null`, a
  primitive is required - and an inline body says `satisfies Schemas['X']`), list parameters (`Query<'/path'>`; a
  filter record is spread into query parameters by `QueryObjectsCustomizer`), the page envelope and the errors
  (`ApiProblem`, the `default` response of every operation, by `ProblemResponsesCustomizer`). The vitest guard
  `src/shared/api/generatedTypes.test.ts` fails on a new hand-written API type; the client-side ones are listed there
  with their reason. A field added to a portal trip record is also named in `AbsentInOldCopies` (`portalApi.ts`):
  the copies kept on the phone may lack it. Generate from a clean compile: an IDE writing into `target/` can hide a
  source `javac` refuses, and publish its record as `{}` (`noSchemaIsEmpty`).
  Guide: `docs/frontend/API_TYPES.md`.
- `ADR-033-live-fleet-map.md` - the live fleet map (V81) lifted from "Deferred" for a prospect migrating
  from Drivin: `GET /api/v1/monitoring/live-fleet[/{tripId}]` (`monitoring.transport:read`) lists the
  `IN_TRANSIT` trips with last position, signal, next stop, ETA (`StopScheduleEngine` over the uncached
  `RoutingPort.quickEstimate`) and an informative state (`ON_TIME`/`AT_RISK`/`LATE`/`NO_SIGNAL`), polled
  by `/live-map` every 25 s - no Realtime. Device positions arrive through one client-agnostic batch
  intake, `POST /api/v1/portal/trips/{tripId}/positions` (`source` `PORTAL_WEB`|`ANDROID_APP`|provider,
  `Idempotency-Key`, out-of-order backfill via `TrackingIntakePort.recordTolerant`), only while the trip
  is on the road; the portal shares via `watchPosition` and the offline outbox. ADR-007's rule is intact.
  A demo position simulator exists only under profile `demo` + `tms.demo.position-simulator.enabled`.
  Contract: `docs/integrations/CARRIER_APP_API_V1.md`.
- `ADR-035-ai-assistance-core.md` - AI assistance behind `AiAssistPort` (`com.ebim.tms.intelligence`):
  deterministic rules decide findings, the model (Anthropic SDK, no tools, structured output) only words
  them, a person confirms any action. Off by default twice (`tms.ai.enabled` + `company_settings.ai_enabled`,
  V77), metered in the append-only `tms.ai_usage` with a daily per-company token budget (429), cached by
  situation, facts minimised (no names, phones, addresses). Copilot briefing and discrepancy explainer.
  Extends ADR-030 (same `ANTHROPIC_API_KEY`; the SDK may live in `ai` and `intelligence.infrastructure`).
- `ADR-036-predictive-delay-risk.md` - IA-8, predictive delay risk learned from the company's own served
  stops (`intelligence.application.delayrisk`): a transparent, smoothed weight-of-evidence model (carrier,
  carrier x zone, destination, route, vehicle type, weekday, window hour, plan slack, running delay,
  open incidents, leg slowness) with a leave-one-out-fitted scale, no ML infrastructure. Per company in
  `tms.delay_risk_model` (V84, RLS); below `tms.delay-risk.min-samples` the deterministic ETA rule answers
  (`RULE`). `GET /intelligence/delay-risk/trips|backtest` (`intelligence.copilot:read` +
  `monitoring.transport:read`), `POST /fit` (`intelligence.settings:manage`); nightly fit OFF by default.
  Feeds the copilot's `DELAY_RISK`, the live map and the trip workspace. Facts come from planning through
  `StopPunctualityService`. A prediction informs a person: it never moves a lifecycle (ADR-007's spirit)
  and never notifies a customer (ADR-032).
- `ADR-037-dynamic-replanning.md` - re-optimising a trip **on the road** (only PENDING stops move; start
  = current stop after service, else last position < 30 min, else last resolved stop, else origin;
  never worse; `/apply` 409 on stale version or changed pending set; driver told in the trip chat and a
  portal banner; customers via the ETA-moved trigger; no warehouse event once shipped) and **urgent
  order insertion** into today's DRAFT/CONFIRMED trips, or an IN_TRANSIT one only with goods on board.
  Proposes, a person applies. Amends ADR-034 §5 and ADR-013 §9.
- `ADR-038-commerce-and-erp-order-connectors.md` - order connectors (V87, `com.ebim.tms.integration.<layer>.connector`):
  Shopify and WooCommerce push HMAC-signed webhooks to `/integration/v1/connectors/{id}/shopify|woocommerce`
  (a chain of its own, no bearer; signature over the raw bytes first, then ADR-021/ADR-017 in the service);
  Odoo is pulled over JSON-RPC (`stock.picking` outgoing, by `write_date`, SKIP LOCKED lease, polling off by
  default, optional chatter note write-back). Orders, destinations and cancellations go only through
  `OrderIntakePort`, `LocationIntakePort` and `OrderHoldPort` (a cancellation is a hold, ADR-025 D-03); each
  connector acts as an integration credential it is created with. Secrets sealed by the V35 vault; the event
  log is idempotent on (connector, topic, external id, payload hash) and keeps the payload only until success.
  Permissions `integration.client:read|manage`. Contract: `docs/integrations/ORDER_CONNECTORS_V1.md`.
  Its V92 addendum adds Jumpseller (`Jumpseller-Hmac-Sha256`, base64, hooks token), Tiendanube/Nuvemshop
  (`x-linkedstore-hmac-sha256`, hex, app secret; the body's `store_id` must match, then the order is read from
  the REST API with a second sealed secret - the access token - and that answer is the payload) and SAP
  Business One Service Layer, pulled like Odoo (Login cookie `B1SESSION`/`ROUTEID`, paged `Orders` or
  `DeliveryNotes` by `UpdateDate|UpdateTime`, Logout always, re-login on 401; optional tracking-link
  write-back into a `U_` field or appended to `Comments`; a per-connector pinned certificate SHA-256 instead of
  ever disabling TLS; private networks only with `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK`, never loopback
  or link-local).

Database and security detail lives in `docs/database/DATA_MODEL.md`,
`docs/database/MIGRATION_STRATEGY.md` and `docs/security/RLS_STRATEGY.md`.

Read these before changing schema, security or module boundaries. If an implementation must deviate, add a new ADR instead of silently diverging.

## Local environment notes

- Maven is not installed globally; use the Maven wrapper (`./mvnw`) committed with the backend.
- `JAVA_HOME` is not exported in the shell profile; Java 21 is on `PATH`. Set `JAVA_HOME` if a tool requires it.
- The Docker daemon may be stopped. Testcontainers-based integration tests require Docker Desktop to be running; when it is unavailable, document it as an environment blocker instead of claiming tests passed.

## Deferred by decision (do not introduce early)

ERP integration, Kafka/microservices/event sourcing, Supabase Realtime and Storage (except evidence, ADR-020). Add them only when a concrete requirement and an ADR justify them.

Order intake from e-commerce (Shopify, WooCommerce, Jumpseller, Tiendanube) and from Odoo and SAP Business
One is not on this list: ADR-038 and its V92 addendum, on a concrete requirement (prospects migrating from
Drivin; EBIM is an Odoo and SAP B1 partner). Odoo and SAP B1 are **order-intake connectors only** - their
documents become TMS orders, and a note (Odoo) or the tracking link (SAP B1, a `U_` field or appended to
Comments) may be written back. ERP integration as master-data synchronisation (customers, products, prices,
invoices) and Dynamics stay deferred.

Route optimisation has left this list under ADR-034, on a concrete requirement (a prospect migrating
from Drivin): sequence and multi-vehicle VRPTW behind `RouteSequenceOptimizer`, on jsprit. It
proposes and a person applies; nothing resequences a trip by itself, and never after dispatch.
Live re-optimisation of trips in execution stays out, with automatic arrival detection.

EWM integration has left this list: v1 was merged into `dev` on 2026-09-28 (PR #13) under ADR-013
and `docs/integrations/WAREHOUSE_EXECUTION_V1.md` - signed webhook + plan pull towards the warehouse,
`dispatch-confirmations` and `warehouse-milestones` back. It stays contract-only: no shared table, no
foreign key, no warehouse state in `TripStatus`. Extending it needs the contract doc updated, not a
new ADR, unless a principle of ADR-013 changes.

Live fleet map tracking has left this list under ADR-033 (2026-11-30), on a concrete requirement (a
prospect migrating from Drivin's control tower). It is a **polled** map (`/live-map`, every 25 s) of the
trips on the road, fed by the carrier's device (portal PWA, the Android driver app) and any
`TrackingIntakePort` feed. What stays deferred around it: Supabase Realtime (no push channel), live
re-optimisation of trips in execution, automatic arrival detection, and any lifecycle moved by a position - ADR-007's rule is
unchanged. `/shipment-tracking` (ADR-019) remains a report of what the warehouse dispatched, not a live map.

GPS/telematics has left this list under ADR-007: TMS owns a normalised position contract, its
storage and its sampling policy. The ADR-007 addendum (2026-11-30, V85, requirement: a prospect
migrating from Drivin) ships the first vendor adapters - **Geotab** (MyGeotab JSON-RPC, polled),
**Wialon** (Gurtam Remote API, polled; what most LatAm GPS resellers run) and a **signed generic
webhook** for any other vendor (Sitrack, Wisetrack, Tracktec...) - as per-company connections in
«Configuración › Proveedores GPS» (`tms.gps_provider_connection`, `tms.gps_device_mapping`). Vendor
credentials are sealed with the V35 key (`TMS_WEBHOOK_SECRET_KEY`) and never returned; polling is off
unless `tms.gps.polling.enabled`. Every vendor position goes through `TrackingIntakePort` (strict
sampling), only for a vehicle whose trip is `IN_TRANSIT`, and still never moves a lifecycle. Another
vendor-specific adapter still needs a concrete customer requirement; the generic webhook is the default
answer. Contract: `docs/integrations/GPS_PROVIDERS_V1.md`.

Stop ETA has left this list under ADR-011, because the objection to it expired rather than being
overruled: V27 refused per-stop planned times on the grounds that "there is nothing to put in
them", and V38/ADR-010 (per-leg driving time), V14 (service time) and V11 (service windows) have
since supplied every term. TMS computes an arrival estimate on request, stamps it with the
provenance of the weakest leg behind it, and leaves a visible gap wherever a leg could not be
measured. Route optimisation - choosing the sequence rather than scheduling it - has since left the
list too (ADR-034, above), and on the **route master** an AI assistant may *propose* a stop order that
a person applies and saves (ADR-030).

Geofencing is a circle on a location and nothing more (ADR-011). **Automatic arrival detection
remains deferred**, and ADR-007's rule is not weakened by the circle existing: a position informs a
person and never moves a lifecycle. `actual_arrival_at` is written by whoever arrived.
