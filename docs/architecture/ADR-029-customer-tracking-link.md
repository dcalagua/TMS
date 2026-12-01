# ADR-029 - A customer tracking link: one order, an unguessable token, a minimal public read

- **Status:** Accepted and implemented (V74, 2026-10-22)
- **Date:** 2026-10-22
- **Relates to:** ADR-003 (company scope), ADR-005 (tenant RLS for `tms_app`), ADR-009 (order execution
  lifecycle), ADR-011 (stop ETA), ADR-017 (commercial access), ADR-018 (carrier portal and the
  restrictive carrier policy), ADR-021 (tenant lifecycle).
- **Migration:** `V74__customer_tracking_link.sql` (number assigned by the backlog; V70-V73 belong to
  parallel branches and land first)
- **Backlog:** evaluation 2026-10-22, item 6 («¿dónde está mi pedido?» por WhatsApp)

## Context

Until now TMS had **no** surface for the final customer: no mail, no SMS, no WhatsApp and no public
page. The only unauthenticated business path was `/system/info` (`PublicApiPaths`). In the LatAm market
the question «¿dónde está mi pedido?» arrives by WhatsApp, and the competitors answer it with a link
that opens on a phone without signing in.

A link that works without a session is, by definition, a bearer credential that anyone holding the
message can use, and the first path in this product that serves tenant data to an anonymous caller. So
this ADR is mostly a threat model.

## Threat model

| # | Threat | Control |
|---|---|---|
| T1 | **Guessing / enumerating tokens** | 256 random bits (`SecureRandom`, 32 bytes, base64url, 43 chars). A malformed token is refused without touching the database. Every anonymous miss is counted per client address and the address is throttled after a small number (rate limit, below). |
| T2 | **Database leak reveals working links** | Only `sha256(token)` is stored (`token_hash`, unique). The raw token exists in the creation response and nowhere else - not in a column, not in the audit trail, not in a log line this code writes. A plain SHA-256 is enough because the input has 256 bits of entropy; a slow KDF protects low-entropy secrets, which this is not. |
| T3 | **A forwarded message outlives its purpose** | Every link expires: a hard cap set at creation (`tms.tracking-links.max-lifetime`, 30 days) **and** a soft end 7 days after the order reaches a final state (`after-closure`, delivered / partly delivered / failed / cancelled), whichever comes first. The office can revoke any link at any time; revocation is one-way. |
| T4 | **Cross-order / cross-tenant leakage** | A token resolves to exactly one `(company_id, order_id)`. The only statement on the anonymous path that runs on the owner connection is `SELECT id, company_id FROM tms.tracking_link WHERE token_hash = ?`. Everything after it runs as `tms_app` with `tms.company_id` set to *that* company (ADR-005), so RLS filters every read to the link's tenant, and every query also names the order and the company in Java. |
| T5 | **Over-disclosure** | A fixed, minimal projection (below). No prices, no amounts, no weights, no other orders, no addresses (the destination's *name* only), no driver, no phone, no photos or signatures, no internal ids. The plate is masked by default and can be hidden per company. Tests assert the JSON keys, not just the values. |
| T6 | **Existence oracle** | Unknown, malformed, expired, revoked, tenant-inactive and commercially-suspended links all answer the **same** `404` with the same body. |
| T7 | **The public path widens the API** | A security chain of its own, matched to `${base}/public/**`, with no bearer-token processing at all, `GET ${base}/public/tracking/{token}` the only permitted route and `denyAll()` for anything else under the prefix. `PublicApiPaths` names it; tests prove the chain exposes nothing else and that a token for this path does not authenticate anywhere else. |
| T8 | **PostgREST / Supabase anon reads the table** | The table lives in `tms` (ADR-004), which the Data API does not expose; no grant to `anon`/`authenticated`; RLS enabled with tenant policies for `tms_app` only. The public read goes through Spring, never through Supabase. |
| T9 | **A carrier user reads the shipper's customer links** | `p_carrier_scope` restrictive policy (ADR-018 shape): a carrier transaction sees no row. |
| T10 | **Leaking the token through Referer, caches or search engines** | `Referrer-Policy: no-referrer` (both chains), `Cache-Control: no-store`, `X-Robots-Tag: noindex, nofollow`; the frontend page sets `<meta name="robots" content="noindex">` and `referrer=no-referrer`. |
| T11 | **Denial of service / scraping** | Per-address fixed-window limit on all requests and a tighter one on misses, per-token limit on hits, all in a bounded in-memory map. Behind a load balancer the address is the forwarded one (`server.forward-headers-strategy: framework` in `prod`). |
| T12 | **Abuse from inside (an employee mass-generating links)** | `orders.tracking_link:manage` is its own permission (admins and planners, not viewers); at most 5 live links per order; every generate and every revoke is an audit event on the order (`TRACKING_LINK_CREATED`, `TRACKING_LINK_REVOKED`) carrying the link id and expiry, never the token. |

**Accepted risks, stated:** the link is a bearer credential - whoever has the WhatsApp message sees the
status of that one order until it expires or is revoked. The token is in the URL path, so the hosting
platform's access logs for the static frontend (and any reverse proxy in front of the API) see it; that
is inherent in a shareable link and is why T3 caps its life. The in-memory rate limit is per instance; a
CDN/WAF in front of the deployment is the outer layer and is not this ADR's to configure.

## Decision

1. **One table, `tms.tracking_link`** (V74): `company_id`, `order_id` (composite FK to the order, ADR-003),
   `token_hash` (64 hex, unique), `expires_at`, `revoked_at` / `revoked_by` / `revoke_reason`
   (all-or-nothing), `created_by`, `last_viewed_at`, `view_count`. No `DELETE` for `tms_app`; a trigger
   keeps identity columns immutable and revocation one-way, against the owner too.
2. **Owned by `orders`.** The link is "per order", the permission is `orders.tracking_link:manage`, and
   the endpoints hang off the order: `GET|POST /api/v1/orders/{id}/tracking-links`,
   `POST /api/v1/orders/{id}/tracking-links/{linkId}/revoke`. The execution facts (trip, stop, ETA,
   delivery) belong to planning and are read through a new port, `OrderTrackingPort`, implemented by
   planning in SQL over its own tables - the direction `OrderFulfillmentPort` already established.
   A trip stop's share action calls the same order endpoint for the order on that stop: a link is never
   scoped to a stop or a trip, because a stop serves several customers.
3. **Public read: `GET /api/v1/public/tracking/{token}`**, read-only. Resolution in two steps on two
   connections: hash → `(link id, company)` on the owner connection, then the projection under a
   `PublicTrackingAuthentication` that binds the connection to that company as `tms_app` and carries no
   authorities. The view counter is updated in the scoped step. The commercial gate (ADR-017) is
   consulted: a suspended contract serves no link. A tenant suspension (ADR-021) does not stop reads, so
   it does not stop the link either.
4. **The projection** (`PublicTrackingView`): company display name; order number and external
   reference; destination **name**; overall status `RECEIVED | PLANNED | IN_TRANSIT | ARRIVED |
   DELIVERED | PARTIALLY_DELIVERED | REJECTED | NOT_DELIVERED | CANCELLED`; a timeline
   (registered, planned, en ruta, llegó, outcome) with the instants that are known; an arrival window
   for the stop while it is still ahead (the ETA of ADR-011 widened to a one-hour window, else the
   stop's service window); carrier display name; plate per company setting; POD summary (receiver's
   first name and initial, delivered at); the company's time zone; and the link's effective expiry.
   Draft trips are not shown - a plan nobody confirmed is not a promise to a customer.
5. **Plate per company**: `company_settings.tracking_plate_display` (`MASKED` default, `HIDDEN`). There
   is deliberately no `FULL`: a full plate plus a time and a place is more than "where is my order"
   needs.
6. **Office UX**: «Compartir seguimiento» in the order drawer and on each order of a trip stop. The raw
   token is shown once, right after generation; copy link and «Enviar por WhatsApp», which opens
   `https://wa.me/?text=<prefilled Spanish message>` - no WhatsApp API, no phone number stored. The
   list shows each link's state, expiry and views, and revokes with a reason.
7. **Public page**: `/t/:token` in the frontend, outside every authenticated layout, eTMS brand,
   Spanish/English, built for a 390 px phone, calling the API without an `Authorization` header.

## Consequences

- The first anonymous tenant-data path exists, behind its own chain; `EndpointContractTest` lists it
  under `UNGUARDED_BY_DESIGN` with this ADR as the reason.
- Notifications (sending the link automatically on dispatch) stay out: there is still no mail/SMS
  transport in the product. The link is shared by a person.
- Live map position is not in the projection: positions inform the office (ADR-007) and the customer
  page would become a fleet tracker for anyone with the message.

## Addendum (V80, 2026-11-30) - the delivery survey, the one anonymous write

ADR-032 sends the link automatically, and the «entregado» message invites the customer to rate the
delivery on the same page. That makes `${base}/public/**` carry its **first write**:
`POST /api/v1/public/tracking/{token}/survey` with `{rating: 1..5, comment?: <=500}`. The read stays as
it was; the projection gains one block, `survey: {available, submitted, rating}` - the stars on file,
never the comment.

### What changes in the chain

`PublicTrackingSecurityConfig` permits exactly one more matcher, `POST ${base}/public/tracking/*/survey`
(`PublicApiPaths.trackingSurvey()`). Every other method on that path, any deeper path and any other path
under `/public` is still `denyAll()` and answers the same `404`. CSRF stays disabled because the chain is
stateless and reads no cookie or bearer token - there is no ambient credential for a forged request to
ride on; the token in the path is the whole credential, as for the read. `EndpointContractTest` lists
`PublicTrackingController#survey` under `UNGUARDED_BY_DESIGN` with this addendum as the reason.

### Threat model of the write

| # | Threat | Control |
|---|---|---|
| S1 | **Writing without a link** (enumeration, forged ids) | The same resolution as the read: well-formed token -> hash -> `(link, company)` on the owner connection, then everything as `tms_app` bound to that company. The body carries no order id, no company, no name, no phone - the link decides which order is rated. |
| S2 | **Rating someone else's order** | One link names one order (T4); RLS and the Java predicate both scope the insert to that company and order. A link for order A can only ever write A's survey. |
| S3 | **Ballot stuffing / changing the rating** | One survey per order (`uq_delivery_survey_order`) and per link; the insert is `ON CONFLICT DO NOTHING`; a repeat answers `200` with what is on file (`alreadySubmitted: true`). `tms_app` holds `SELECT, INSERT` only - no `UPDATE`, no `DELETE`: a rating, once given, is the customer's word. |
| S4 | **Rating before anything happened** | Only when the order reached a delivery outcome (delivered, partly, rejected, not delivered). Otherwise the same `404` as a dead link - the write is not an oracle for the order's state beyond what the read already shows. |
| S5 | **A dead link writes** | Revoked, expired (hard cap or 7 days after closure), unknown or malformed tokens, inactive tenants, withdrawn commercial access (ADR-017) and a **suspended tenant (ADR-021 - no writes from anyone)** are all the same `404`; a suspended tenant's page shows `survey.available = false`. |
| S6 | **Abuse of the free-text field** | `comment` is bounded (Bean Validation 500, CHECK 500, trimmed, blank = null), stored as text and rendered by React as text - never HTML. It is shown to the office only, in the satisfaction tile, never on the public page. |
| S7 | **Flooding** | The read's limits apply to the write: per-address requests per minute, per-token requests, and every refusal counts as a miss towards the enumeration brake. One row per order bounds the storage whatever the traffic. |
| S8 | **A carrier session reads the ratings** | `p_carrier_scope` restrictive policy on `tms.delivery_survey` (ADR-018 shape). |

**Accepted risk, stated:** whoever holds the message can rate the delivery, once, as anyone holding it
can already see it. The rating is a signal for the office, not a contractual record.

### What the office reads

`GET /api/v1/delivery-surveys/summary?from&to` (`orders.order:read`): count, average, distribution 1-5,
an NPS-like score (5 promoters, 4 passive, 1-3 detractors) and the latest comments with their order
numbers - the «Satisfacción de entrega» tile on the reports page.

The consequence above that said notifications "stay out" is superseded by ADR-032.

## Addendum 2 (V86, 2026-11-30) - the embeddable tracking widget

The competitors (Drivin among them) give the shipper a widget for its own website: the customer types the
order number and something only they know, and sees where the order is. A link per order (this ADR) needs
somebody to send it; the widget needs nothing sent. V86 adds it, on the same anonymous chain and with the
same projection, behind a second proof instead of a bearer token.

### Shape

- **Per company, one widget** (`tms.tracking_widget`): a **public** key `wk_` + 24 letters and digits, an
  on/off switch, up to 20 allowed origins (`https://host[:port]`, `http` only for `localhost`, canonical,
  no path, no wildcard) and a colour. Office: «Configuración › Widget de seguimiento», `GET|PUT
  /tracking-widget`, `POST /tracking-widget/rotate-key`, guarded by V80's
  `notification.customer_message:read` / `notification.customer_policy:manage` - no new permission.
- **The snippet** `<script src="<frontend>/widget.js" data-key="wk_..." data-color="#RRGGBB" async>`
  injects an iframe to the frontend route **`/w/:widgetKey`** (`referrerpolicy="origin"`, sandboxed to
  scripts, same-origin and forms). The page asks for the order number and **the last four digits of the
  consignee's phone**, and shows the same `TrackingCard` as `/t/:token`.
- **One new anonymous route**: `POST ${base}/public/tracking/widget/{widgetKey}/lookup`
  `{orderNumber, verification, embedOrigin?}`. On success it issues a tracking link
  `issued_for = 'WIDGET'` that lives **30 minutes** (`tms.tracking-widget.link-lifetime`), is not listed in
  the office's drawer and does not count towards T12's cap, and answers `{trackingToken, trackingPath,
  tracking}` where `tracking` is exactly `PublicTrackingView`. The page refreshes through the ordinary
  `GET /public/tracking/{token}`.
- **Why the phone's last four digits.** The data must support it: the order has no postal code and the
  integration contract carries no consignee document. The consignee's phone does exist - the order's
  notice contact (V80) or else the destination's delivery contact (V75), the `ORDER_THEN_DESTINATION`
  rule the notices already follow. An order with neither cannot be looked up from the widget.
- **The number** may be TMS's `order_number` (upper-cased) or the shipper's `external_reference`, each on
  an index (V10's unique number, V86's partial `(company_id, external_reference)`); at most five
  candidates, newest first.

### Resolution, as for a link

The key resolves to `(widget, company, enabled, origins)` in **one statement on the owner connection**
(`TrackingWidgetDirectory`) - what it reads is public by nature. Then the company's scope
(`CompanyScopeLoader`: inactive company -> 404), then everything else under
`PublicTrackingAuthentication`, i.e. as `tms_app` bound to that company with RLS on: the commercial gate
(ADR-017), **the tenant lifecycle (ADR-021): a lookup writes - a link, a lockout count - so a suspended
tenant answers the same 404** (`TenantSuspensionCoverageTest` lists the route as unscoped with this
reason), the widget re-read under RLS, the candidates, the phones, the lockout, the link, the projection.

### Threat model

| # | Threat | Control |
|---|---|---|
| W1 | **Enumerating orders** (which numbers exist, whose order is whose) | Every refusal is the **same 404 with the same body**: malformed input, unknown or disabled key, origin not allowed, inactive/suspended/withdrawn tenant, no such order, wrong digits, locked order, order without a phone. Validation is in the service, not Bean Validation, so a bad field is not a 400 that names it. **Every answer - found or not - takes at least `minimum-response-time` (400 ms)**, so the extra work of a near miss (the lockout upsert) is not visible in the timing. The number alone yields nothing. |
| W2 | **Brute-forcing the four digits** (10,000 values) | Four layers. (a) Per address: 10 lookups a minute, and 5 misses in ten minutes block the address entirely until the window rolls, before any database work. (b) Per widget key: 120 lookups a minute from all addresses together. (c) **Per order, in the database** (`tms.tracking_widget_lockout`, one atomic upsert, so concurrent guesses from many addresses cannot race past it): 5 wrong values inside 24 hours lock the order for 24 hours, during which **even the right digits find nothing** - a locked order is not even checked. A right answer clears the count. (d) The proof is never echoed and is compared in constant time. With the defaults an attacker gets 5 guesses per order per day: 0.05 % a day, about 1.5 % over a link's 30-day life, for one order whose number they already know. |
| W3 | **The key is public, so anyone can use it** | By design: the key identifies a company, it opens nothing. A key copied onto another site still needs a number and the digits, and is subject to W2. The office can **rotate** it (old snippets stop working; the CORS memory forgets it within 30 s). |
| W4 | **Origin spoofing** | The allowed origins are **not a security boundary** - any client outside a browser can claim any `Origin` or `embedOrigin`. They are a courtesy to the shipper: a *browser* cannot lie about either, so a third-party page cannot put the shipper's widget on its own site. CORS for the lookup admits the TMS frontend and exactly the key's origins (`WidgetAwareCorsConfigurationSource`), `POST` only, `Content-Type`/`Accept` only, no credentials; other origins get the CORS refusal before the endpoint. The iframe's page reports its parent from `location.ancestorOrigins` (not settable by the embedding page in Chromium and WebKit), else the referrer `widget.js` asks for, and **fails closed** (`"null"`) when framed by an origin it cannot establish. |
| W5 | **Clickjacking / framing on unlisted sites** | A per-key `frame-ancestors` header cannot be expressed on the static host (Amplify's custom headers are static; the iframe route is the SPA, not the API). The control is W4: on an unlisted site the widget renders but every lookup is a 404, and the page has no state-changing action besides the delivery survey that any holder of the resulting link already has. A deployment behind an edge that can compute headers may add `frame-ancestors` from the key's origins; nothing in the product depends on it. |
| W6 | **Disclosure beyond the link** | The answer is `PublicTrackingView` unchanged (T5): no price, address, driver, phone or internal id; the plate masked or hidden per company. The digits typed are never stored or logged (`PublicWidgetLookupRequest.toString()` omits them). |
| W7 | **Cross-tenant reads** | The key decides the company; the candidates are read with the company in the predicate and under RLS, so company B's widget never finds company A's order, and B's wrong guesses on A's number count nothing against A's order. `tms.tracking_widget` and `tms.tracking_widget_lockout` carry the tenant policy and the restrictive carrier policy. |
| W8 | **Link sprawl** | Widget links live 30 minutes and are limited by W2; they are rows like any link (revocable, expiring), excluded from the office's list only because they belong to whoever looked. |
| W9 | **Abuse of the iframe channel** | The page posts only `{type: "etms-widget-height", height}` to its parent; `widget.js` accepts it only from the TMS origin and from its own iframe, and clamps the height. No order data crosses `postMessage`. |

**Accepted risks, stated.** The in-memory limits (a, b) are per instance, like T11's; the per-order
lockout (c) is in the database and holds across instances. Locking an order is something an attacker who
knows its number can do on purpose - a denial of the widget for that one order, for a day; the customer
still has the link from WhatsApp or email. The per-key ceiling can likewise slow one shipper's widget under
a flood. Whoever knows an order's number and the receiver's phone can follow that order - which is the
point.

## Addendum 3 (V93, 2026-11-30) - the delivery receipt PDF («Descargar constancia»)

ADR-041 section 8 adds the second anonymous read: `GET /api/v1/public/tracking/{token}/proof-of-delivery`,
the order's «Constancia de entrega» as a PDF (`application/pdf`, `attachment`, `constancia-<orderNumber>.pdf`).

### What changes in the chain

- `PublicApiPaths.trackingProofOfDelivery()` = `{base}/public/tracking/*/proof-of-delivery`, `GET` only,
  permitted in `PublicTrackingSecurityConfig`; every other verb and any deeper path stays `denyAll` -> 404.
- Same controller, same order of checks: the rate limiter first (per address, per link, misses), so a
  throttled caller renders nothing; then `PublicTrackingService.receipt`, which resolves the token exactly as
  `view` does (hash -> link -> company, `PublicTrackingAuthentication`, the commercial gate) and answers the
  **same 404** for a malformed, unknown, revoked or expired link, an inactive tenant - and an order **not
  handed over yet**. Each 404 counts as a miss.
- A read: ADR-021 keeps it open while a tenant is suspended, like the page. `TenantSuspensionCoverageTest`
  asserts that no write route exists on the path.
- Headers: the chain's (`no-store`, `noindex`, `no-referrer`, frames denied).
- `EndpointContractTest` lists `PublicTrackingController#proofOfDelivery` as unguarded by design;
  `PublicTrackingSecurityTest` covers the route (served, same 404, misses, only `GET`, rate limit first).

### Minimisation (T5 holds)

The PDF shows what the page shows - company, order number and reference, destination name, the outcome
and its times, the receiver as first name and initial, the carrier's name, the plate masked or absent per
`tracking_plate_display` - plus the delivery photos, the signature and **what the customer paid at the
door**. The amount is the customer's own payment and the receipt is theirs; the page's JSON projection does
not carry it (its key set is unchanged). Never: driver, address, prices, shipment number, any internal id -
asserted by `DeliveryReceiptComposerTest` and `CashOnDeliveryIntegrationTest`, which search the PDF text for
UUIDs, the driver, the full receiver name, the plate and the shipment number.

### Frontend

`/t/:token` shows «Descargar constancia» once the order was handed over; `/t/:token/constancia` (the link
the «Entregado» message carries, ADR-032 addendum 2) starts the download.
