# TMS by EBIM - Order connectors v1 (Shopify, WooCommerce, Jumpseller, Tiendanube, Odoo, SAP Business One)

For the deployment and implementation team. Decision record: `docs/architecture/ADR-038-commerce-and-erp-order-connectors.md`
(and its V92 addendum). Migrations: `V87__order_connectors.sql`, `V92__order_connectors_jumpseller_tiendanube_sapb1.sql`.

An order connector makes a shop's or an ERP's (Odoo, SAP Business One) orders appear in TMS on their own, through the
same intake as the partner API (`INBOUND_API_V1.md` sections 5-6): same validation, same totals, same
tenancy, same audit. Nobody writes code.

| Platform | Direction | Authenticated by | Topics / records |
|---|---|---|---|
| Shopify | shop -> TMS webhook | `X-Shopify-Hmac-Sha256` = base64 HMAC-SHA256 of the raw body | `orders/create`, `orders/updated`, `orders/cancelled` |
| WooCommerce | shop -> TMS webhook | `X-WC-Webhook-Signature` = base64 HMAC-SHA256 of the raw body | `order.created`, `order.updated`, `order.deleted` |
| Jumpseller | shop -> TMS webhook | `Jumpseller-Hmac-Sha256` = base64 HMAC-SHA256 of the raw body (hooks token) | `order_created`, `order_updated`, `order_paid`, `order_canceled` |
| Tiendanube / Nuvemshop | shop -> TMS webhook (ids only), then TMS reads the order from the REST API | `x-linkedstore-hmac-sha256` = hex HMAC-SHA256 of the raw body (app secret); the read uses the store's access token | `order/created`, `order/updated`, `order/paid`, `order/cancelled` |
| Odoo (14+) | TMS -> Odoo JSON-RPC pull | user + API key | `stock.picking` outgoing, states `assigned`/`confirmed` (create), `cancel` (hold) |
| SAP Business One (Service Layer) | TMS -> Service Layer pull | CompanyDB + user + password (session cookie) | `Orders` or `DeliveryNotes`, open (create), cancelled (hold) |

## 1. Before you start (deployment)

| Setting | Why |
|---|---|
| `TMS_WEBHOOK_SECRET_KEY` (`tms.integration.webhooks.secret-key`), 32+ random characters | Seals every connector secret (AES-256-GCM). Without it a connector cannot be given a key (503). |
| `TMS_CONNECTORS_PUBLIC_API_BASE_URL` (optional) | The public origin of the API as a shop reaches it, e.g. `https://tms-api.example.com`. Only used to show the full webhook URL; blank = the screen builds it from the API address the browser uses. |
| `TMS_CONNECTORS_ODOO_POLLING_ENABLED` (default `false`) | Scheduled Odoo reading. Off: only «Sincronizar ahora» reads. |
| `TMS_CONNECTORS_ODOO_POLL_INTERVAL` (default `5m`), `..._PAGE_SIZE` (50) | How often each Odoo connector is read and how many deliveries per read. |
| `TMS_PUBLIC_BASE_URL` (`tms.customer-notifications.public-base-url`) | Base of the customer tracking link written back to Odoo and SAP B1. |
| `TMS_CONNECTORS_TIENDANUBE_API_BASE_URL` (default `https://api.tiendanube.com/v1`) | Where TMS reads Tiendanube orders. Nuvemshop (Brazil): `https://api.nuvemshop.com.br/v1`. |
| `TMS_CONNECTORS_TIENDANUBE_USER_AGENT` | Tiendanube requires a User-Agent with the app name and a contact, e.g. `TMS by EBIM (soporte@example.com)`. |
| `TMS_CONNECTORS_SAPB1_POLLING_ENABLED` (default `false`) | Scheduled SAP B1 reading. Off: only «Sincronizar ahora» reads. |
| `TMS_CONNECTORS_SAPB1_POLL_INTERVAL` (`5m`), `..._PAGE_SIZE` (50), `..._MAX_PAGES` (10) | How often each SAP B1 connector is read, documents per page, pages per poll. |
| `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK` (default `false`) | Admits private-network addresses (RFC 1918, IPv6 ULA, CGNAT) for SAP B1 connectors only, when TMS reaches B1 over a VPN. Loopback and link-local (cloud metadata) stay refused; http stays refused. |

Network:

- The webhook routes `/integration/v1/connectors/{id}/shopify|woocommerce|jumpseller|tiendanube` must be reachable from the
  internet over **https** (Shopify refuses http). They need no credential header; the signature is the
  credential.
- Odoo must be reachable from the TMS server over https at a public address. A private or http Odoo is
  refused unless `TMS_WEBHOOK_ALLOW_PRIVATE_TARGETS` / `..._INSECURE_TARGETS` are set (local tests only).
- TMS must reach `api.tiendanube.com` (or the Nuvemshop host) over https.
- **SAP Business One Service Layer must be reachable from the TMS server over https.** It usually runs on the
  customer's own network (port 50000). Either publish it (reverse proxy with an allow-list of the TMS egress
  IP) or connect the TMS environment to that network with a site-to-site VPN and set
  `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK=true` for that environment. Without either, the connector is
  refused at save time with a message that says so.

Permissions: `integration.client:read` to see connectors, `integration.client:manage` to create, change,
test, sync and retry. No new permission.

## 2. Creating a connector (any platform)

Configuración › Integraciones › **Conectores de pedidos** › «Nuevo conector»:

1. Choose the platform.
2. Follow the steps shown for it (also below).
3. Name, key (Shopify signing key / WooCommerce secret / Jumpseller hooks token / Tiendanube app client
   secret / Odoo API key / SAP B1 password) and, for Odoo, URL, database and user; for Tiendanube, store
   number and access token; for SAP B1, Service Layer URL, CompanyDB, user, documents and optional
   certificate fingerprint.
4. Mapping: **origin** (where these orders ship from - required), priority, days to the service date,
   default country, statuses that create, statuses that hold, release for planning on arrival, geocode new
   destinations, Odoo note write-back, SAP B1 tracking-link write-back.
5. «Crear conector». The drawer stays open with the **webhook URL** to paste in the shop.

Creating a connector also creates an integration credential named «Conector <plataforma>: <nombre>»
(visible under Entrada › Credenciales). The connector acts as it. Revoking or deactivating it stops the
connector - that is the emergency switch.

## 3. Shopify

1. Shopify admin › Configuración › Notificaciones › **Webhooks**.
2. Create three webhooks, format **JSON**, URL = the connector's webhook URL, latest API version:
   «Creación de pedido» (`orders/create`), «Actualización de pedido» (`orders/updated`),
   «Cancelación de pedido» (`orders/cancelled`).
3. Copy the key shown under the webhook list («Tus webhooks se firmarán con …») into the connector's key.
   If a custom app creates the webhooks through the API instead, the key is that app's client secret.
4. Enable the connector and place a test order. Event log: «Pedido creado».

Mapping: `id` -> external reference; `name` (#1001) -> customer reference; `financial_status` against the
accept list (default `paid, partially_paid, authorized`); `shipping_address` (with Shopify's coordinates)
-> destination; shipping/order/customer phone -> notice contact; line `sku` (else `SHOPIFY-<variant>`) ->
material, `grams` -> unit weight; lines with `requires_shipping = false` are dropped; a note attribute
named `delivery_date` / `fecha_entrega` (YYYY-MM-DD) -> service date.

## 4. WooCommerce

1. WordPress › WooCommerce › Ajustes › Avanzado › **Webhooks** › «Añadir webhook».
2. Estado «Activo», Tema «Pedido creado», Versión de la API «WP REST API v3», URL de entrega = the
   connector's webhook URL.
3. «Secreto»: the same key saved in the connector («Generar» in TMS creates and copies one). Save.
   WooCommerce sends a ping (`webhook_id=..`); TMS answers 200 and the webhook stays active.
4. Repeat for «Pedido actualizado» and «Pedido eliminado».

Mapping: `id` -> external reference; `number` -> customer reference; `status` against the accept list
(default `processing`), cancel list (default `cancelled, refunded, failed`) holds; `order.deleted` holds;
`shipping` (else `billing` when no shipping address) -> destination; `*_gmt` timestamps (UTC); line `sku`
(else `WOO-<product>[-<variation>]`) -> material (WooCommerce sends no line weight: the warehouse material
profile of that SKU, if any, supplies it); meta `_delivery_date` / `delivery_date` -> service date.

## 5. Odoo

1. In Odoo, a user with read access to Inventory and Contacts (and to post notes if write-back is on).
2. Preferences › Account Security › **New API Key**. Paste it as the connector key.
3. URL (`https://company.odoo.com`), database name, user login.
4. «Probar conexión»: logs in and counts outgoing deliveries in the accept states.
5. Enable, then «Sincronizar ahora». Scheduled reading needs `TMS_CONNECTORS_ODOO_POLLING_ENABLED=true`.

What is read: `stock.picking` with `picking_type_code = outgoing`, `state` in accept + cancel states,
`write_date >= cursor`, ordered by `write_date, id`; its `partner_id` (`res.partner`: street, city, state,
zip, `country_code`, mobile/phone, email, `partner_latitude/longitude`), its `stock.move` lines
(`product_id`, `product_uom_qty`, `product_uom`) and their `product.product` (`default_code`, `weight`,
`volume`). The service date is `date_deadline`, else `scheduled_date`, in the company's zone. External
reference = picking id; customer reference = `WH/OUT/00012 (S00042)`.

Write-back (optional): a note on the picking when TMS registered the order (TMS number + customer
tracking link) and when it was delivered. Nothing else is written to Odoo.

## 5b. Jumpseller (V92)

1. Jumpseller admin › Cuenta › **API**: copy the store's **Hooks Token** into the connector's key.
2. Configuración › Notificaciones › **Webhooks**: one webhook per event with the connector's webhook URL -
   «Pedido creado» (`order_created`), «Pedido actualizado» (`order_updated`), «Pedido pagado» (`order_paid`),
   «Pedido cancelado» (`order_canceled`).
3. Enable the connector and place a paid test order. Event log: «Pedido creado». If the hooks token is
   regenerated in Jumpseller, paste the new one in TMS (every delivery is `401` until then).

Signature: `Jumpseller-Hmac-Sha256` = base64 HMAC-SHA256 of the raw body under the hooks token. Event:
header `Jumpseller-Event` (absent = `order_updated`; the order's status still decides).

Mapping: body `{"order": {...}}` (or the order itself); `id` -> external reference and `#<id>` customer
reference; `status` normalised (`Paid` -> `paid`, `Pending Payment` -> `pending_payment`, `Canceled` ->
`canceled`) against the lists (default accept `paid`, cancel `canceled`); `order_canceled` holds;
`shipping_address`: `address` + `street_number`, `complement`, `municipality` (comuna) as city, `region`,
`postal`, `country` (ISO code), `latitude/longitude`; name + surname (else `customer.fullname`); phone from the
address or the customer; `products`: `sku` (else `JUMPSELLER-<variant>`), `name`, `qty`, `weight` (kg per
unit); an `additional_fields` entry labelled «Fecha de entrega» / `delivery_date` (YYYY-MM-DD) -> service date.
Times `2026-11-28 15:15:30 UTC`.

## 5c. Tiendanube / Nuvemshop (V92)

Tiendanube webhooks are registered through its API by an app, not in the store admin. EBIM (or the integrator)
uses its Tiendanube **partner app** (permission `read_orders`):

1. Install the app in the store. The OAuth installation returns the **store number** (`user_id`) and an
   **access token**. Paste both in the connector, and the app's **client secret** as the connector key.
2. Register the webhooks with that token, one per event, pointing at the connector's webhook URL:
   `POST https://api.tiendanube.com/v1/{store}/webhooks` with `{"event": "order/created", "url": "<webhook URL>"}`
   (also `order/updated`, `order/cancelled`; `order/paid` optionally). Headers: `Authentication: bearer <token>`,
   `User-Agent: <app name> (<contact>)`.
3. «Probar conexión» reads the store's webhooks with the token: OK when the three order events point at this
   connector; otherwise it lists the missing ones.
4. Enable and place a paid test order. Event log: «Pedido creado».

Signature: `x-linkedstore-hmac-sha256` = HMAC-SHA256 of the raw body under the app secret, hex (base64 is
accepted too). The app secret is the app's, shared by every store that installed it: TMS also requires the
body's `store_id` to be this connector's, else `200 IGNORED` and nothing is read or stored.

Each webhook carries only `{store_id, event, id}`; TMS then reads `GET {api}/{store}/orders/{id}` and stores
**that** answer as the event (so a retry of an unchanged order is `DUPLICATE`, a changed one is a new event).
If Tiendanube's API cannot be reached the webhook is answered `503` with nothing stored, and Tiendanube retries.

Mapping: `id` -> external reference, `#<number>` -> customer reference; `payment_status` against the lists
(default accept `paid, authorized`); `status = cancelled`, a `cancelled_at` or `order/cancelled` holds;
`shipping_address`: `address` + `number`, `floor` + `locality` (barrio), `city`, `province`, `zipcode`,
`country`; name, phone and email from the address / contact / customer; `products`: `sku` (else
`TIENDANUBE-<variant>`), `name`, `quantity`, `weight` (kg per unit) and `width x height x depth` (cm) as unit
volume. Tiendanube has no delivery date: the connector's offset applies. Times `2026-11-28T13:02:11+0000`.

## 5d. SAP Business One - Service Layer (V92)

1. In SAP B1, a user with read access to Sales Orders (or Deliveries) and Business Partners (and update on
   them if write-back is on).
2. Service Layer URL (`https://b1.company.com:50000`, without `/b1s/v1`), **CompanyDB**, user and password.
   The Service Layer must be reachable from TMS over https (see section 1, Network).
3. Self-signed certificate (the Service Layer default): paste its **SHA-256 fingerprint** in the connector -
   `openssl s_client -connect b1.company.com:50000 </dev/null | openssl x509 -noout -fingerprint -sha256`.
   TMS then trusts exactly that certificate for this connector and nothing else; TLS verification is never
   switched off. A certificate from a public CA needs no fingerprint. Changing the URL or the fingerprint asks
   for the password again.
4. Documents: **Pedidos de cliente** (`Orders`, default) or **Entregas** (`DeliveryNotes`).
5. «Probar conexión» logs in, counts the open documents and logs out. Enable, then «Sincronizar ahora».
   Scheduled reading needs `TMS_CONNECTORS_SAPB1_POLLING_ENABLED=true`.

What is read: `POST /b1s/v1/Login` (session cookie `B1SESSION`, plus `ROUTEID` behind the load balancer; an
expired session is renewed once), then pages of
`GET /b1s/v1/Orders?$select=DocEntry,DocNum,CardCode,CardName,NumAtCard,DocDate,DocDueDate,CreationDate,UpdateDate,UpdateTime,DocumentStatus,Cancelled,ShipToCode,Address2,AddressExtension,DocumentLines&$filter=(DocumentStatus eq 'bost_Open' or Cancelled eq 'tYES') and (UpdateDate gt '<d>' or (UpdateDate eq '<d>' and UpdateTime ge '<t>'))&$orderby=UpdateDate asc,UpdateTime asc,DocEntry asc`
(`Prefer: odata.maxpagesize=<page size>`, following `odata.nextLink`), the page's business partners
(`BusinessPartners?$select=CardCode,CardName,Phone1,Cellular,EmailAddress`), and `POST /b1s/v1/Logout`. The
cursor (`2026-11-28|16:20:00`) is the last document's `UpdateDate|UpdateTime`; the first sync reads every open
document.

Mapping: `DocEntry` -> external reference; `DocNum (NumAtCard)` -> customer reference; open creates,
`Cancelled = tYES` holds (`SAP_B1_CANCELLED`); `DocDueDate` -> service date; ship-to address
(`AddressExtension`: street + number, building/block, city, county, zip, country) named «<CardName> -
<ShipToCode>»; `Cellular` (else `Phone1`) -> notice contact; `DocumentLines`: `ItemCode` -> material
(weight and volume come from the warehouse material profile of that code), `ItemDescription`, `Quantity`,
`MeasureUnit`; on an open sales order a closed line (already delivered) is left out.

Write-back (optional): the customer tracking link of each order TMS created, `PATCH Orders(<DocEntry>)`:
into a **user-defined field** you name (`U_TMS_TRACKING`, alphanumeric 254, created in B1 for TMS) or, with
no field, **appended** to `Comments` as `TMS <number>: <link>` - never replacing what is there, and not
written at all if it would exceed B1's 254 characters (use a UDF then).

## 6. What happens to each delivery

| Result | Meaning | What to do |
|---|---|---|
| Pedido creado / actualizado / Sin cambios | Applied through the order intake | - |
| Retenido | A cancellation became a blocking hold on the order | A planner lifts it or cancels the order |
| Omitido | Status not in the lists, stale delivery, order already planned, cancellation of an unknown order | Read the detail |
| Fallido | A rule refused it (no country, inactive origin, invalid data) | Fix the cause, then «Reintentar» in the event log |
| (none) DUPLICATE | The same bytes arrived again (platform retry or replay) | Nothing - it was not applied twice |

HTTP answers to the shop: `200` stored (whatever the result), `401` bad signature (nothing stored),
`404` unknown connector, `409` connector disabled (the shop retries), `423` tenant suspended (ADR-021,
the shop retries). Tiendanube also: `200 IGNORED` for another store's webhook, `503 UPSTREAM_UNAVAILABLE` when
the order could not be read from its API (nothing stored; Tiendanube retries). Shopify retries failed
deliveries for up to 48 hours and may remove a webhook that keeps failing; re-create it if a long suspension
removed it.

## 7. Troubleshooting

- **401 on every delivery:** the key in TMS is not the one the platform signs with (Shopify: the key under
  the webhook list, not the API access token; WooCommerce: the webhook's «Secreto»).
- **Fallido «La dirección no trae país…»:** set «País por defecto» and retry.
- **Odoo «rechazó el usuario o la clave API»:** wrong database name, user login or key; keys are per user.
- **Odoo «La URL de Odoo no está permitida»:** not https or not a public address.
- **Nothing arrives and «Sin clave» shows:** save a key; a connector without one cannot be enabled.
- **Jumpseller 401:** the hooks token was regenerated, or the API token was pasted instead of the hooks token.
- **Tiendanube «rechazó el token de acceso»:** the app was uninstalled or lacks `read_orders`; reinstall and
  paste the new token. **Every webhook IGNORED:** the store number in TMS is not the one that installed the app.
- **SAP B1 «La URL de SAP B1 no está permitida»:** http, or a private address without
  `TMS_CONNECTORS_SAPB1_ALLOW_PRIVATE_NETWORK` (and a VPN). **«no es de confianza»:** self-signed certificate -
  pin its SHA-256. **«no coincide con la huella»:** the certificate was renewed; pin the new one (and re-enter
  the password). **«rechazó la base, el usuario o la contraseña»:** CompanyDB is the database name, not the
  company's display name.

## 8. Tests

`WebhookSignatureTest` (Shopify/WooCommerce/Jumpseller base64, Tiendanube hex), `ConnectorMappersTest` and
`ConnectorMappersIITest` (real-shaped Shopify, WooCommerce, Odoo, Jumpseller, Tiendanube and SAP B1 payloads in
`src/test/resources/connectors/`), `JsonRpcOdooGatewayTest`, `ServiceLayerSapB1GatewayTest` (stub Service
Layer: login cookies, paging over `nextLink`, session expiry -> re-login, logout, SSRF, pinned self-signed
certificate generated at test time), `WebhookTargetPolicyTest` (private-network widening),
`OrderConnectorIntegrationTest` and `OrderConnectorsIIIntegrationTest` (PostgreSQL + local stubs of Odoo,
Tiendanube and Service Layer: create, replay, stale, cancellation hold, retry, store mismatch, API outage,
write-back, tenant isolation, suspension). Frontend: `OrderConnectorsPanel.test.tsx`, `orderConnectors.test.ts`.
