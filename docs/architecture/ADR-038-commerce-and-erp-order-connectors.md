# ADR-038 - Order connectors: Shopify, WooCommerce and Odoo as order intake

- **Status:** Accepted and implemented (V87, 2026-11-30); addendum V92 (Jumpseller, Tiendanube, SAP Business One)
- **Date:** 2026-11-30
- **Relates to:** ADR-001 (React -> Spring Boot -> PostgreSQL), ADR-003 / ADR-005 (company tenancy, RLS),
  ADR-012 / ADR-017 / ADR-021 (tenant gates), ADR-022 (material profile copied onto a line), ADR-025 D-03
  (a cancellation is a hold, never a cancel), ADR-029 / ADR-032 (tracking link, consignee phone),
  ADR-010 addendum (geocoding port), INBOUND_API_V1 (the intake every connector reuses).
- **Migration:** `V87__order_connectors.sql` 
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

Dynamics (Jumpseller, Tiendanube and SAP Business One were listed here and are now the V92 addendum below);
master-data sync from an ERP (customers, products, prices); writing fulfilment
or tracking numbers back into Shopify/WooCommerce; an OAuth app listing in the Shopify App Store (a
custom app or the admin webhook key is enough for one shop).

---

## Addendum - Jumpseller, Tiendanube and SAP Business One (V92, 2026-11-30)

- **Status:** Accepted and implemented (`V92__order_connectors_jumpseller_tiendanube_sapb1.sql`; numbered V92
  because V91 is reserved by a parallel branch).
- **Why:** the three remaining platforms Drivin advertises for Chile, Argentina/Brazil and the SAP mid-market.
  Same requirement as the decision above (prospects migrating from Drivin), same doors, same event log.

### A1. Jumpseller - one more signed webhook

`POST /integration/v1/connectors/{id}/jumpseller`, events `order_created`, `order_updated`, `order_paid`,
`order_canceled` (header `Jumpseller-Event`; a delivery without it is read as `order_updated` and the order's
status decides). Signature: `Jumpseller-Hmac-Sha256` = base64 HMAC-SHA256 of the raw body under the store's
**Hooks Token** - the connector secret. Status is the order `status` normalised (`Pending Payment` ->
`pending_payment`); defaults: `paid` creates, `canceled` holds. The comuna (`municipality`) is the
destination's city; an `additional_fields` entry labelled like a delivery date is the service date.

### A2. Tiendanube / Nuvemshop - a signed webhook that carries ids, then a read

`POST /integration/v1/connectors/{id}/tiendanube`, events `order/created`, `order/updated`, `order/paid`,
`order/cancelled` (in the body). Signature: `x-linkedstore-hmac-sha256` = HMAC-SHA256 of the raw body under
the **app secret**, hex-encoded as Tiendanube's PHP example does (`hash_hmac`); a base64 value is accepted too
- same MAC, constant-time comparison.

Two consequences of the platform's shape, both decided here:

1. **The store must match.** An app secret signs the webhooks of *every* store that installed the app, so a
   valid signature does not say which store. The connector stores its `tiendanube_store_id`; a webhook whose
   `store_id` differs is answered `200 IGNORED` and nothing is read or stored.
2. **The order is read, and the read is the payload.** The webhook body is `{store_id, event, id}`; TMS reads
   `GET {api}/{store_id}/orders/{id}` with `Authentication: bearer <access token>` and a `User-Agent` naming
   the app (Tiendanube requires both), through `BoundedHttp` (2 MB, 10 s). The **answer** is the event payload,
   so a retry maps what was read and the idempotency key changes exactly when the order does (a Tiendanube
   retry of an unchanged order is `DUPLICATE`). An API that cannot be reached answers the webhook `503` with
   nothing stored - Tiendanube retries. A `404` on a cancellation maps the webhook body itself (a hold); on
   anything else it is `IGNORED`.

The access token is a second sealed secret (`api_token_ciphertext|algorithm|hint`, V35 vault, never returned,
view `apiTokenConfigured` + `apiTokenHint`); an enabled Tiendanube connector must hold one
(`ck_order_connector_enabled_api_token`). The API base is **deployment** configuration
(`tms.connectors.tiendanube.api-base-url`, Nuvemshop's host for Brazil); a tenant supplies only digits (store
and order ids, checked before they enter the path), so no tenant input chooses the host. Webhooks are
registered by the integrator through the API; «Probar conexión» reads `GET /{store}/webhooks` with the token
and reports which of the three order events point at this connector.

### A3. SAP Business One - pulled through Service Layer, like Odoo

Same shape as section 5 (claim with `FOR UPDATE SKIP LOCKED`, per company, suspension first, scheduled polling
**off by default** - `tms.connectors.sapb1.polling.enabled` - and «Sincronizar ahora»):

- `POST /b1s/v1/Login` with `CompanyDB`, `UserName` and `Password` (the connector secret); the session is the
  `B1SESSION` cookie plus `ROUTEID` behind Service Layer's load balancer, sent on every call. A `401`
  (Service Layer's idle timeout) logs in once more and repeats the call. `POST Logout` always closes the poll,
  after a failure too.
- `GET Orders` (or `DeliveryNotes`, per connector) with `$select` of the header, `AddressExtension` and
  `DocumentLines`, `$filter=(DocumentStatus eq 'bost_Open' or Cancelled eq 'tYES') and (UpdateDate, UpdateTime)
  >= cursor`, `$orderby=UpdateDate,UpdateTime,DocEntry`, pages of `Prefer: odata.maxpagesize` following
  `odata.nextLink` (kept only as a path under `/b1s/v1/`), at most `max-pages` per poll. The cursor is
  `YYYY-MM-DD|HH:mm:ss`; equal timestamps are re-read and recognised as duplicates. B1 stores those in server
  local time; they are only compared with each other.
- The business partners of a page (`Cellular`/`Phone1`, `EmailAddress`) in one call. The stored payload is
  `{kind, document, partner}`.
- Mapping: `DocEntry` is the external id (the document's stable key); `DocNum` - with the customer's
  `NumAtCard` - is the number people use and the customer reference; `DocDueDate` the service date; the ship-to
  address of the document (`ShipToCode`, `AddressExtension`); lines by `ItemCode` (the warehouse material
  profile supplies weight and volume, ADR-022), and on an open sales order a closed line (already delivered)
  does not travel. Status: `cancelled` (`Cancelled = tYES`) holds as `SAP_B1_CANCELLED`, `open` creates.
- **Write-back (opt-in) writes a field**, which section 5 refuses for Odoo. It is narrower than it sounds: only
  the customer tracking link (ADR-029), only into a user-defined field the customer created for TMS
  (`U_...`), or appended to `Comments` - never overwriting what a person wrote, and not written at all when it
  would not fit B1's 254 characters. `Comments` is not read back into the payload, so TMS's own write-back
  does not look like a new version of the document.
- **TLS.** Service Layer ships with a self-signed certificate. Verification is never switched off: a connector
  may pin the SHA-256 of its server's certificate, and that certificate - only it, within its validity dates -
  is trusted for that connector (`PinnedCertificateTrustManager`); the JDK trust store and every other call are
  untouched. Changing the URL **or** the pin requires the password again (NS-07).
- **Network.** The URL is held to the outbound SSRF rule (https, no credentials, re-checked on every call). B1
  usually lives on the customer's private network: a deployment that reaches it over a VPN sets
  `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK=true`, which admits RFC 1918 / IPv6 ULA / CGNAT addresses **for
  SAP B1 connectors only**; loopback, link-local (cloud metadata), the wildcard and multicast stay refused.

### A4. What did not change

No new permission (`integration.client:read|manage`, `orders.order:read` for the order's source). The two new
webhook routes are on `OrderConnectorWebhookSecurityConfig`'s chain under the same rules (NS-01 body bound,
signature before anything else, suspension and commercial access in the service - `TenantSuspensionCoverageTest`
and `EndpointContractTest` list them). A cancellation is a hold. Dynamics stays out of scope.
