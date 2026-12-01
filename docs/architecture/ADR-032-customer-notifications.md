# ADR-032 - Customer notifications: policies, a transactional outbox and a messaging port

- **Status:** Accepted and implemented (V80, 2026-11-30)
- **Date:** 2026-11-30
- **Relates to:** ADR-005 (tenant RLS for `tms_app`), ADR-011 (stop ETA), ADR-013 (dispatch from the
  warehouse), ADR-017 (commercial access), ADR-018 (carrier portal and the restrictive carrier policy),
  ADR-021 (tenant lifecycle), ADR-029 (customer tracking link - and its addendum for the survey),
  ADR-031 (MailHub, the only other outbound channel).
- **Migration:** `V80__customer_notifications_and_delivery_survey.sql` (V77-V79 and V81-V83 belong to
  parallel branches)

## Context

ADR-029 gave the final customer a page - «¿dónde está mi pedido?» - but a person had to share it. The
competitors (Drivin and similar) message the customer on their own: «tu pedido salió» with the ETA and
who delivers, «el conductor está cerca», «entregado» with a satisfaction survey, through WhatsApp or SMS
providers (Meta, Twilio, Infobip...), and let the operator decide which message goes to whom. ADR-029's
consequences said explicitly that sending the link automatically stayed out "because there is no
mail/SMS transport in the product". This ADR adds that transport, and the rules around it.

Three constraints shaped it:

1. **The business operation must never pay for the by-product.** A dispatch, an arrival or a delivery
   must commit even if the notification feature is misconfigured, a provider is down, or this code has a
   bug.
2. **The tracking token is never stored** (ADR-029 T2). A message that carries a link cannot be
   rendered once and kept.
3. **Data minimisation** (ADR-029 T5) applies to a message exactly as to the page: no prices, no
   addresses, a masked plate per company setting, no driver.

## Decision

### 1. Policies per company and event (`tms.customer_notification_policy`)

Seven events, `shared.notification.CustomerNoticeType`: `TRIP_DISPATCHED` («Tu pedido salió», with the
arrival window and the link), `ETA_UPDATED` («Nueva hora estimada»), `DRIVER_NEARBY` (the previous stop
was resolved: «eres la siguiente entrega»), `DRIVER_ARRIVED` (the vehicle reported arrival at the stop),
`DELIVERED` (with the survey invitation), `PARTIALLY_DELIVERED`, `DELIVERY_FAILED` (rejected, failed or
not attempted).

A row holds: `enabled`, `channel` (`WHATSAPP` | `SMS`), `recipient_rule` (`DESTINATION_CONTACT` - the
V75 contact of the destination; `ORDER_CONTACT` - the consignee phone of the order; the default
`ORDER_THEN_DESTINATION`), `template_body` with `{{placeholders}}`, an optional provider `template_key`
(WhatsApp's approved template name), `include_tracking_link` and, for `ETA_UPDATED`, the threshold in
minutes (default 30). **Sparse: an event without a row is off.** Nothing is seeded for any tenant; the
built-in Spanish texts are shown by the settings screen until a company saves its own.

The order has no phone of its own and the integration contract carries none, so
`tms.order_notification_contact` (owned by this module) holds the consignee's phone for one order and an
**opt-out** that wins over every policy.

### 2. A messaging port with three adapters

`notification.application.CustomerMessagingPort` (`send(OutboundMessage) -> SendResult`, `supports(channel)`,
`isReady()`), one implementation chosen by `tms.customer-notifications.provider`:

| Provider | What it does | Configuration (environment) |
|---|---|---|
| `LOG` (default) | Records the message as **sent** with id `log-<row id>`; nothing leaves the system. The whole flow - policies, triggers, history, link, survey - works with no provider, which is what a demo needs. | none |
| `WHATSAPP_CLOUD` | Meta WhatsApp Business Cloud API, `POST {api}/{phone-number-id}/messages`, bearer token. With `template_key`: a **template message** whose body parameters are the policy's placeholders in order of first appearance (`{{1}}` = the first one used). Without it: a text message, which Meta accepts only inside the customer's 24-hour window. WhatsApp only. | `WHATSAPP_CLOUD_TOKEN`, `WHATSAPP_CLOUD_PHONE_NUMBER_ID`, `WHATSAPP_CLOUD_API_URL` (default `https://graph.facebook.com/v21.0`), `WHATSAPP_CLOUD_LANGUAGE` (`es`) |
| `TWILIO` | Twilio Programmable Messaging, `POST /Accounts/{sid}/Messages.json`, HTTP Basic, form-encoded. SMS, and WhatsApp with `whatsapp:` prefixes. | `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, `TWILIO_SMS_FROM` and/or `TWILIO_WHATSAPP_FROM`, or `TWILIO_MESSAGING_SERVICE_SID` |

An unknown provider name falls back to `LOG` with a warning - a typo must neither take the product down
nor send. Credentials are never logged (`toString()` redacts them), and neither is a message's text: it
carries the token. **Email is not a channel**: the only mail transport is MailHub (ADR-031), which sends
templates it holds, and the destination master has no email address. A MailHub channel is a later,
separate decision.

HTTP status mapping: 2xx sent; 408, 429 and 5xx retryable; any other 4xx permanent (a bad number, an
unapproved template - waiting fixes nothing). Network errors are retryable.

### 3. Triggers, in the transaction of the fact, through a savepoint

Planning raises the facts through `shared.notification.CustomerNotificationPublisher` - the shape of the
in-app `NotificationPublisher` (V32): `planning.application.CustomerNoticeTrigger` composes one
`CustomerNotice` per order concerned (orders on the trip or stop, the arrival window computed with the
same `shared.notification.CustomerDisclosure` the public page uses, carrier and vehicle ids), and is
called from:

| Fact | Where | Notice |
|---|---|---|
| Trip dispatched (office or warehouse, ADR-013) | `TripAlertPublisher.dispatched` | `TRIP_DISPATCHED` per order |
| Stop arrived | `TripStopExecutionService` (office and carrier portal) | `DRIVER_ARRIVED` per order of the stop |
| Stop resolved (completed / skipped / failed) | `TripStopExecutionService` | `DRIVER_NEARBY` per order of the next unresolved stop |
| Delivery result recorded (office and portal) | `TripAlertPublisher.deliveryRecorded` | `DELIVERED` / `PARTIALLY_DELIVERED` / `DELIVERY_FAILED` - not for a result more than 24 h old |
| ETA recomputed on a trip in transit (ADR-011) | `StopEtaService.recompute` | `ETA_UPDATED`, only if the customer was already given an estimate on this trip and the new one moved at least the threshold |

`notification.application.CustomerNotificationRecorder` writes one `QUEUED` row of
`tms.customer_notification` per notice whose policy is on, with `INSERT ... ON CONFLICT (company_id,
dedupe_key) DO NOTHING`. The dedupe key is `TYPE:order:trip[:distinction]` (the stop for arrivals and
"nearby", the estimate in minutes for ETA changes), so a retried dispatch queues once.

**It never fails the business change**, at two levels: Java (every failure is caught and logged) and
PostgreSQL (the statements run inside a JDBC **savepoint**, rolled back on failure - otherwise one failed
statement would abort the whole transaction). And they are **JDBC, not JPA**, on purpose: a JPA query
inside the savepoint would auto-flush the caller's pending business changes into it, and rolling the
savepoint back would then silently undo them while Hibernate believed them written.

The carrier portal records arrivals and deliveries in a carrier session (ADR-018, V70), so V80's carrier
policies are command by command: a carrier session may **read the policies** (which notices are on -
templates, nothing personal) and **insert into the outbox**, and may never read, update or retry a
message, read a consignee phone or read a survey.

### 4. The worker: outbox, retries, tenant gates

`CustomerNotificationDispatchService`, on a `fixedDelay` (`tms.customer-notifications.poll-interval`,
10 s), with the webhook dispatcher's three phases (V35): **claim** (`UPDATE ... FOR UPDATE SKIP LOCKED`
with a lease, owner connection, commits before any send), **compose and send** per company under
`SystemJobAuthentication` (connection bound to that company as `tms_app`, so RLS filters every read
again), **record** (`REQUIRES_NEW`, one per message). Safe on several instances; at-least-once, with the
row id as idempotency key towards the provider.

Composition happens in the worker, on every attempt: the policy as it is now (switched off meanwhile ->
`SKIPPED / POLICY_DISABLED`), the order (`OrderReferencePort`), the destination and its contact
(`DestinationLookupPort`), the order contact and opt-out, the company's country for the phone
(`+51 987...`; unparseable -> `SKIPPED / INVALID_PHONE`; none -> `SKIPPED / NO_RECIPIENT`; opted out ->
`SKIPPED / OPTED_OUT`; channel the provider cannot carry -> `SKIPPED / CHANNEL_NOT_SUPPORTED`), the
carrier name and the plate masked per `company_settings.tracking_plate_display`.

Retries: doubling from `retry-base-delay` (1 min), capped at `retry-max-delay` (30 min), `max-attempts`
(5) then `FAILED`; a permanent refusal is `FAILED` at once. The office can put a `FAILED` message back in
the queue («Reintentar»). **A suspended tenant (ADR-021) or a withdrawn commercial access (ADR-017) sends
nothing**: its rows are pushed out by `suspended-backoff` (15 min), untouched, and leave when it is
active again. An inactive company's rows wait six hours at a time.

### 5. The tracking link is issued at send time; the token lives only in the message

When the policy includes the link and the template uses `{{enlace}}`, the worker asks
`shared.reference.TrackingLinkIssuerPort` (implemented by `orders.TrackingLinkService`) for a fresh link
**at send time**. The raw token goes into the outgoing text and nowhere else: the row stores the body
with `{{enlace}}` rendered as «[enlace de seguimiento]» and the link's id. V80 lets `tms.tracking_link`
hold such links: `issued_for = 'CUSTOMER_NOTIFICATION'` with `created_by` null (a CHECK ties the two),
the identity guard covers the new column, and they **do not count towards the office's five-live-links
cap** (ADR-029 T12), which bounds a person's hand. A retry issues a new link: the previous attempt's token
cannot be recovered, and a link whose message never left is unreachable and expires on its own (30 days,
or 7 after the order closes, as every link). Each message's link is independently revocable from the
order drawer.

### 6. Templates and placeholders

`{{cliente}}` (first name of the destination contact when the message goes to them, else the order's
customer name, else the destination name), `{{pedido}}`, `{{referencia}}`, `{{empresa}}`, `{{destino}}`
(the name - never the address), `{{eta}}` («hoy entre las 14:00 y las 15:00», «mañana hacia las 09:30»,
«durante el día» - never an invented time), `{{transportista}}`, `{{placa}}` (masked or empty per
company), `{{enlace}}`. An unknown placeholder is refused when the policy is saved. No placeholder can
carry a price, an amount, an address, a driver or an internal id. Built-in texts are Spanish, short and
friendly (`CustomerMessageTemplates`).

### 7. Office surfaces and permissions

`GET /customer-notifications/settings`, `PUT /customer-notifications/policies/{event}`,
`GET /customer-notifications` (history: status, event, order, dates), `GET /customer-notifications/summary`,
`POST /customer-notifications/{id}/retry`, `GET|PUT /customer-notifications/orders/{orderId}/contact`.
Two permissions (V80): `notification.customer_policy:manage` (administrators: policies, retry, order
contact) and `notification.customer_message:read` (the four office roles). The order contact may also be
written with `orders.order:manage`. Capabilities `CUSTOMER_NOTIFICATIONS_VIEW|MANAGE`. Frontend:
«Avisos al cliente» (`/settings/customer-notifications`, policies with a live preview; «Avisos enviados»
tab), a notices panel in the order drawer, a «Satisfacción de entrega» tile on the reports page.

## Consequences

- The customer hears about their order without anybody pressing «Compartir». With `LOG`, every message
  is visible in «Avisos enviados» exactly as it would have been sent, minus the token.
- A message is at-least-once: a node dying between the provider's acceptance and the record lets the
  lease lapse and the message go again. The row id is passed as the idempotency key where the provider
  supports one; WhatsApp Cloud does not, so a rare duplicate is possible and accepted.
- `ETA_UPDATED` follows ADR-011: estimates are recomputed on request, never on a timer, so an ETA notice
  happens when somebody recomputes. No background ETA loop is introduced.
- `DRIVER_NEARBY` is "you are next", not a distance: geofences still move nothing (ADR-011) and positions
  still inform people only (ADR-007).
- Policy changes are not written to `tms.audit_event`: the row keeps who changed it last and when, and
  widening the audit vocabulary would restate a constraint every parallel migration restates.
- The delivery survey is the first anonymous **write**; its threat model is the ADR-029 addendum.
- Not done: email, per-recipient language, quiet hours, message templates per customer, provider
  delivery receipts (webhooks back from Meta/Twilio), Infobip. Each is an adapter or a column away.
  (Email: done by the addendum below.)

## Addendum (V86, 2026-11-30) - email through MailHub, several channels, the WhatsApp template pack

Decision 2 said "email is not a channel" because the destination master had no address and MailHub sends
templates it holds. Both objections are answered rather than overruled:

1. **Addresses.** `tms.location.contact_email` (the destination's receiver, office-maintained like V75's
   phone; the integration intake carries it through untouched) and
   `tms.order_notification_contact.contact_email` (per order), both nullable, at most 254 characters, a
   loose `something@domain.tld` CHECK. The recipient rules apply unchanged - the order's address, else the
   destination's. No address: `SKIPPED / NO_RECIPIENT`; a malformed one: `SKIPPED / INVALID_EMAIL` (new).
2. **Templates MailHub holds.** One per event, `tms-aviso-despachado`, `tms-aviso-eta`, `tms-aviso-cerca`,
   `tms-aviso-llegada`, `tms-aviso-entregado`, `tms-aviso-entrega-parcial`, `tms-aviso-no-entregado`
   (`EmailTemplateKeys`), created in MailHub by the deployment. Every one receives the same variables:
   `cliente`, `pedido`, `referencia`, `empresa`, `destino`, `ventana` («hoy de 14:00 a 15:00», else the
   `eta` phrase), `eta`, `transportista`, `placa`, `enlace` (the tracking link, issued at send time as for
   WhatsApp - ADR-029 T2 unchanged), `mensaje` (the policy's text, rendered whole - what the office wrote)
   and `evento`. One MailHub layout using `mensaje` and `enlace` therefore serves all seven.

**Transport.** `MailHubCustomerEmailAdapter` sends through `shared.reference.TemplateEmailPort` (ADR-031),
the one mail port of the product, with the row id as MailHub's idempotency key (a retry after a timeout is
not a second email) and `customer-notification:<id>` as reference. MailHub's refusals are read back into
the usual outcomes (408/429/5xx retry, other 4xx final, no status retry). The EMAIL channel has its **own
provider switch**, `tms.customer-notifications.email-provider` (`LOG` default, `MAILHUB`;
`TMS_CUSTOMER_NOTIFICATIONS_EMAIL_PROVIDER`), apart from the phone provider - a deployment's MailHub
token exists for password resets already, and sending customers email is a separate decision.
`ChannelRoutingMessagingPort` routes by channel and the row records the provider that carried it.

**Several channels per event.** `customer_notification_policy.channels text[]` (1-3 of `WHATSAPP`, `SMS`,
`EMAIL`); `channel` stays as its first element (a CHECK keeps them equal) so V80 readers keep working.
The recorder queues **one row per channel** - each with its own status, retries and history line. The
dedupe key is V80's for WhatsApp and `<key>:<CHANNEL>` for the others, so a fact queued before V86 and
retried after it still queues once. A row whose channel was taken out of the policy meanwhile is
`SKIPPED / POLICY_DISABLED`, as a switched-off policy.

**The WhatsApp template pack.** `docs/integrations/whatsapp-templates/` holds the seven Meta template
definitions (category `UTILITY`, language `es`, body variables `{{1}}..{{n}}`, a dynamic URL button
`<public-base-url>/t/{{1}}` on all but «llegó»), ready for `POST /{waba-id}/message_templates`, a submit
script and the deployment guide (WABA, phone number id, system-user token, approval, environment).
`notification.domain.WhatsAppTemplatePack` fixes each template's name and **parameter order**; when a
policy names a pack template, the adapter sends those parameters in that order whatever the policy's
text says (Meta fills variables positionally), and the tracking token as the button's parameter - the link
is then issued even if the text has no `{{enlace}}`, and saving such a policy with the link off is
refused. A template the deployment created itself keeps decision 2's rule (placeholders of the text, in
order of first appearance). `WhatsAppTemplatePackTest` fails the build if the files and the code drift.

**Office.** «Avisos al cliente» edits the channels as chips, shows the email provider beside the phone one,
suggests the pack template and names the MailHub template; the location form and the order's notices
panel take the email. No new permission.

## Addendum 2 (V93, 2026-11-30) - the amount paid and the delivery receipt in «Entregado»

ADR-041 records cash on delivery. The delivery notices (`DELIVERED`, `PARTIALLY_DELIVERED`) may now say
what the customer paid and link the «Constancia de entrega».

- **Placeholders** (`CustomerMessageTemplates.PLACEHOLDERS`, so the settings screen offers and validates
  them): `{{monto_cobrado}}` (`S/ 150.00`), `{{cobro}}` (a sentence: «Pagaste S/ 150.00 en efectivo.»,
  «Pagaste S/ 150.00 (Efectivo, Yape/Plin).», «Quedan S/ 50.00 a crédito.»), `{{constancia}}` (the receipt
  link). Empty on every other notice and when nothing was collected; the doubled space is tidied away.
- **Composed at send time** in the worker (`CustomerNotificationQueue.prepare`), through
  `shared.reference.CashCollectionLookupPort` (answered by planning). The portal records the payment in the
  same request as the delivery (ADR-041 section 2), so the amount is committed before the message is composed.
- **The receipt link** is the tracking link plus `/constancia` (`<public-base-url>/t/<token>/constancia`):
  issued like `{{enlace}}`, only where the policy allows a link (`include_tracking_link`), and redacted from
  the stored history as «[constancia de entrega]». Email delivery notices always receive `constancia`,
  `monto_cobrado` and `cobro` as MailHub variables (`EmailTemplateKeys.VARIABLES`), so a MailHub layout can
  render a «Descargar constancia» button.
- **The built-in «Entregado» text** gains `{{cobro}}` after «fue entregado ✅».
- **WhatsApp template pack**: unchanged. `tms_pedido_entregado` keeps its tracking URL button, whose page
  offers «Descargar constancia»; an approved template cannot take a parameter that may be empty, so the amount
  is not added to it. A company that wants the amount in WhatsApp uses a policy text with `{{cobro}}` or its
  own approved template.
