# ADR-038 - Order connectors: Shopify, WooCommerce and Odoo as order intake

- **Status:** Accepted and implemented (V88, 2026-11-30)
- **Date:** 2026-11-30
- **Relates to:** ADR-001 (React -> Spring Boot -> PostgreSQL), ADR-003 / ADR-005 (company tenancy, RLS),
  ADR-012 / ADR-017 / ADR-021 (tenant gates), ADR-022 (material profile copied onto a line), ADR-025 D-03
  (a cancellation is a hold, never a cancel), ADR-029 / ADR-032 (tracking link, consignee phone),
  ADR-010 addendum (geocoding port), INBOUND_API_V1 (the intake every connector reuses).
- **Migration:** `V88__order_connectors.sql` (number to be confirmed by the integrator)
- **Contract for the deployment team:** `docs/integrations/ORDER_CONNECTORS_V1.md`

## Context

Drivin, the competitor prospects migrate from, creates orders automatically from e-commerce (Shopify,
WooCommerce, Jumpseller, Tiendanube) and lists ERP connectors (SAP Business One, Dynamics, Odoo). TMS
had the inbound partner API (`/integration/v1/orders`, `tmsc_` credentials with scopes) and signed
outbound webhooks: everything a developer needs, nothing a shop owner can use. A shop on Shopify or a
company on Odoo has no developer to write the code between them and TMS.

CLAUDE.md lists **ERP integration** under "Deferred by decision". Shopify and WooCommerce are not ERPs;
Odoo is. The concrete requirement that lifts Odoo - and only as described here - is a prospect migrating
from Drivin whose orders live in Odoo, and EBIM being an Odoo partner that deploys it. What stays
deferred is ERP integration as master-data synchronisation: customers, products, prices, invoices.

## Decision

### 1. A connector is code inside TMS that calls the existing doors

`tms.order_connector` (one per shop or Odoo database, per company) and `tms.order_connector_event` (what
arrived and what TMS did). A connector writes **only** through:

- `LocationIntakePort` - the destination, exactly as `POST /integration/v1/locations` would;
- `OrderIntakePort` - the order, exactly as `POST /integration/v1/orders`, keyed on
  `(connector.external_source, platform id)`. Every rule of that path holds: totals derived by
  `OrderTotals`, an order already `PLANNED`/`CANCELLED` is not rewritten, `markReadyForPlanning` runs the
  ADR-014 eligibility and never overrides it;
- `OrderHoldPort.placeFromIntegration` - a cancellation (ADR-025 D-03, see 4);
- `OrderNotificationContactPort` (new, implemented by `notification`) - the shop's phone becomes the V80
  notice contact when the order has none. Fill-only: a person's entry or opt-out always wins.

There is no second, more permissive door into orders or locations, and no new permission.

### 2. Each connector acts as an integration credential

Creating a connector issues a `tms.integration_client` (through `IntegrationClientService`, audited as
`CREDENTIAL_CREATE`) with scopes `integration.order:write` and `integration.location:write`, whose
secret nobody ever sees. Every connector job installs that credential's `IntegrationPrincipal` on the
thread, so:

- `TenantScopedDataSource` runs every statement as `tms_app` bound to the connector's company (RLS);
- the audit trail names `integration-client:<clientId>`; a hold names it in `created_by_client` (the
  V54 actor rule needs no change);
- an administrator who deactivates or revokes that credential stops the connector, with the screen they
  already know.

Administration reuses `integration.client:read|manage`. Which connector an order came from is readable
with `orders.order:read` as well (`GET /api/v1/order-connectors/order-sources/{orderId}`): it names a
shop and an order number, never the configuration.

### 3. Shopify and WooCommerce push signed webhooks, on a chain of their own

`POST /integration/v1/connectors/{connectorId}/shopify|woocommerce`. A shop cannot send a bearer token;
it signs the body (`base64(HMAC-SHA256(secret, raw body))` in `X-Shopify-Hmac-Sha256` /
`X-WC-Webhook-Signature`). `OrderConnectorWebhookSecurityConfig` (`HIGHEST_PRECEDENCE`, before the
partner chain) admits exactly those two POSTs and reads no credential. The controller takes the body as
`byte[]`, so the bytes verified are the bytes received. Order of checks in `CommerceWebhookService`:

1. the connector id is resolved on the owner connection (`OrderConnectorDirectory`, one equality on a
   primary key returning the company - the `TrackingTokenDirectory` pattern); unknown, wrong platform,
   inactive company or revoked credential: `404`;
2. the signature, in constant time, before anything is read or written: wrong or missing `401`, and
   nothing is stored;
3. ADR-021 suspension (`423 TENANT_SUSPENDED`) and ADR-017 commercial access, applied by the service
   because no chain filter sees this route (`TenantSuspensionCoverageTest` lists both routes with this
   reason and checks the call stays); a disabled connector answers `409` so the shop retries and nothing
   is lost while it is off;
4. idempotency: the event is keyed on `(connector, topic, external id, SHA-256 of the payload)`. A
   platform retry or a replayed capture is `200 DUPLICATE` and applies nothing. A delivery older (by the
   platform's `updated_at`) than the newest one applied is `SKIPPED` as stale, so an out-of-order retry
   cannot roll an order back;
5. the mapped order is applied as the connector's credential (1, 2). A stored delivery is answered `200`
   whatever its business outcome: a `FAILED` event is retried from TMS, where its reason is visible.

The webhook secret (Shopify's signing key or app secret, WooCommerce's webhook secret) is typed by a
person, sealed with the V35 vault (`WebhookSecretVault.seal`, AES-256-GCM under
`tms.integration.webhooks.secret-key`) and never returned - views carry a four-character hint.

### 4. A cancellation is a hold

Shopify `orders/cancelled` (or a `cancelled_at`), WooCommerce `order.deleted` or a status in the
connector's cancel list, Odoo `state = cancel`: a **blocking** hold with reason code
`<TYPE>_CANCELLED`, attributed to the connector credential, which stops release, planning and dispatch
until a planner decides (ADR-025 D-03). An order already delivered or cancelled in TMS is `SKIPPED`; a
cancellation of an order TMS never received is `SKIPPED`.

### 5. Odoo is pulled, never pushes

JSON-RPC at `<base>/jsonrpc`: `common.authenticate` with an API key, then `object.execute_kw`
`search_read` on `stock.picking` with `picking_type_code = outgoing` and `state` in the mapped states
(default `assigned, confirmed`; `cancel` holds), incremental by `write_date >= cursor` (equal timestamps
re-read and recognised as duplicates, so none is lost at a page boundary), with `res.partner`,
`stock.move` and `product.product` read in three batched calls. The four answers are the event payload,
so a retry maps exactly what was read.

- Scheduled polling is **off by default** (`tms.connectors.odoo.polling.enabled=false`); «Sincronizar
  ahora» polls one connector on request. The scheduler claims due connectors with one
  `UPDATE ... FOR UPDATE SKIP LOCKED` that leases them, so two instances never poll the same Odoo.
- Each poll runs in its company; a suspended tenant (ADR-021) is not polled and its cursor does not move.
- The Odoo base URL is held to the outbound webhook SSRF rule (`WebhookTargetPolicy`): https, a public
  address, no credentials in the URL, re-checked on every call; no redirects.
- Optional, per connector: **write-back as a chatter note** (`message_post`, subtype `mail.mt_note`) when
  TMS registered the order (with the customer tracking link, ADR-029) and when it was delivered. A note,
  never a field: TMS writes no Odoo record.

### 6. Mapping is configuration, not code

Per connector: the origin every order ships from; default priority; service date = the order's explicit
delivery date (Shopify note attribute / WooCommerce meta `delivery_date`, Odoo `date_deadline` or
`scheduled_date`) else the order date in the company's zone plus N days; release for planning on arrival
(subject to ADR-014); default country; geocode new destinations without coordinates (ADR-010 addendum
port); accept and cancel status lists. Lines: the platform SKU becomes the material code (so a warehouse
material profile with that code is copied, ADR-022), weight per unit when the platform has it (Shopify
`grams`, Odoo product `weight`/`volume`); lines that do not ship (Shopify gift cards) are dropped.

A destination is matched by a code derived from the recipient and the address
(`SH-`/`WC-`/`OD-` + 12 hex of a SHA-256) and created through the location intake the first time it
appears; a destination a person later corrected or geocoded is found by its code and never touched
again. Coordinates are taken from the platform when it has them (Shopify, Odoo with geolocation).

### 7. Data protection

The raw payload carries a customer's name, address and phone. It is stored only while the event is
`RECEIVED` or `FAILED` (it is what a retry re-reads) and is nulled the moment the event reaches any other
status (`ck_order_connector_event_payload`). The event view never carries it.

## Consequences

- A shop owner configures Shopify or WooCommerce from the TMS screen in minutes; an EBIM consultant does
  the same for Odoo. No partner code.
- Every rule, audit and tenancy check of the inbound API applies unchanged, because it is the same path.
- The event log answers "did it arrive and what happened", with a retry for what failed.
- A change to an order already planned is not applied: it is logged `SKIPPED` with the reason, for a
  planner to act on (same rule as the partner API, which answers `409`).
- Two shops of the same company that deliver to the same recipient at the same address share the
  destination: it is one physical place.

## Not in this decision

Jumpseller, Tiendanube, SAP Business One and Dynamics (one more mapper and, for push platforms, one more
signature header each); master-data sync from an ERP (customers, products, prices); writing fulfilment
or tracking numbers back into Shopify/WooCommerce; an OAuth app listing in the Shopify App Store (a
custom app or the admin webhook key is enough for one shop).
