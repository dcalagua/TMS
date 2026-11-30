# TMS by EBIM - Order connectors v1 (Shopify, WooCommerce, Odoo)

For the deployment and implementation team. Decision record: `docs/architecture/ADR-038-commerce-and-erp-order-connectors.md`.
Migration: `V87__order_connectors.sql`.

An order connector makes a shop's or an Odoo database's orders appear in TMS on their own, through the
same intake as the partner API (`INBOUND_API_V1.md` sections 5-6): same validation, same totals, same
tenancy, same audit. Nobody writes code.

| Platform | Direction | Authenticated by | Topics / records |
|---|---|---|---|
| Shopify | shop -> TMS webhook | `X-Shopify-Hmac-Sha256` = base64 HMAC-SHA256 of the raw body | `orders/create`, `orders/updated`, `orders/cancelled` |
| WooCommerce | shop -> TMS webhook | `X-WC-Webhook-Signature` = base64 HMAC-SHA256 of the raw body | `order.created`, `order.updated`, `order.deleted` |
| Odoo (14+) | TMS -> Odoo JSON-RPC pull | user + API key | `stock.picking` outgoing, states `assigned`/`confirmed` (create), `cancel` (hold) |

## 1. Before you start (deployment)

| Setting | Why |
|---|---|
| `TMS_WEBHOOK_SECRET_KEY` (`tms.integration.webhooks.secret-key`), 32+ random characters | Seals every connector secret (AES-256-GCM). Without it a connector cannot be given a key (503). |
| `TMS_CONNECTORS_PUBLIC_API_BASE_URL` (optional) | The public origin of the API as a shop reaches it, e.g. `https://tms-api.example.com`. Only used to show the full webhook URL; blank = the screen builds it from the API address the browser uses. |
| `TMS_CONNECTORS_ODOO_POLLING_ENABLED` (default `false`) | Scheduled Odoo reading. Off: only «Sincronizar ahora» reads. |
| `TMS_CONNECTORS_ODOO_POLL_INTERVAL` (default `5m`), `..._PAGE_SIZE` (50) | How often each Odoo connector is read and how many deliveries per read. |
| `TMS_PUBLIC_BASE_URL` (`tms.customer-notifications.public-base-url`) | Base of the customer tracking link written back to Odoo. |

Network:

- The webhook routes `/integration/v1/connectors/{id}/shopify|woocommerce` must be reachable from the
  internet over **https** (Shopify refuses http). They need no credential header; the signature is the
  credential.
- Odoo must be reachable from the TMS server over https at a public address. A private or http Odoo is
  refused unless `TMS_WEBHOOK_ALLOW_PRIVATE_TARGETS` / `..._INSECURE_TARGETS` are set (local tests only).

Permissions: `integration.client:read` to see connectors, `integration.client:manage` to create, change,
test, sync and retry. No new permission.

## 2. Creating a connector (any platform)

Configuración › Integraciones › **Conectores de pedidos** › «Nuevo conector»:

1. Choose the platform.
2. Follow the steps shown for it (also below).
3. Name, key (Shopify signing key / WooCommerce secret / Odoo API key) and, for Odoo, URL, database and user.
4. Mapping: **origin** (where these orders ship from - required), priority, days to the service date,
   default country, statuses that create, statuses that hold, release for planning on arrival, geocode new
   destinations, Odoo note write-back.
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
the shop retries). Shopify retries failed deliveries for up to 48 hours and may remove a webhook that
keeps failing; re-create it if a long suspension removed it.

## 7. Troubleshooting

- **401 on every delivery:** the key in TMS is not the one the platform signs with (Shopify: the key under
  the webhook list, not the API access token; WooCommerce: the webhook's «Secreto»).
- **Fallido «La dirección no trae país…»:** set «País por defecto» and retry.
- **Odoo «rechazó el usuario o la clave API»:** wrong database name, user login or key; keys are per user.
- **Odoo «La URL de Odoo no está permitida»:** not https or not a public address.
- **Nothing arrives and «Sin clave» shows:** save a key; a connector without one cannot be enabled.

## 8. Tests

`WebhookSignatureTest`, `ConnectorMappersTest` (real-shaped Shopify, WooCommerce and Odoo payloads in
`src/test/resources/connectors/`), `JsonRpcOdooGatewayTest` and `OrderConnectorIntegrationTest`
(PostgreSQL + a local stub Odoo: create, replay, stale, cancellation hold, retry, tenant isolation,
suspension, Odoo sync/claim/write-back). Frontend: `OrderConnectorsPanel.test.tsx`, `orderConnectors.test.ts`.
