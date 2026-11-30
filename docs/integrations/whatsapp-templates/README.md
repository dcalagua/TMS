# WhatsApp template pack - deployment guide

TMS tells final customers about their order through WhatsApp (ADR-032). Outside the customer's 24-hour
service window, WhatsApp only lets a business start a conversation with a **template Meta has approved**.
This folder holds those templates, one per customer notice, as the exact JSON payloads Meta's
`POST /{waba-id}/message_templates` expects, and this guide is for the team that deploys TMS for a shipper.

The backend sends **exactly these names and this parameter order** (`notification.domain.WhatsAppTemplatePack`;
`WhatsAppTemplatePackTest` fails the build if the files and the code drift apart).

| Notice (event) | Template name | `{{1}}` | `{{2}}` | `{{3}}` | `{{4}}` | Tracking button |
|---|---|---|---|---|---|---|
| Tu pedido salió (`TRIP_DISPATCHED`) | `tms_pedido_despachado` | cliente | pedido | empresa | eta | «Seguir mi pedido» |
| Nueva hora estimada (`ETA_UPDATED`) | `tms_nueva_hora_estimada` | cliente | pedido | eta | | «Seguir mi pedido» |
| El conductor está cerca (`DRIVER_NEARBY`) | `tms_conductor_cerca` | cliente | transportista | pedido | | «Seguir mi pedido» |
| El vehículo llegó (`DRIVER_ARRIVED`) | `tms_conductor_llego` | cliente | transportista | destino | pedido | none |
| Entregado (`DELIVERED`) | `tms_pedido_entregado` | cliente | pedido | | | «Calificar entrega» |
| Entrega parcial (`PARTIALLY_DELIVERED`) | `tms_entrega_parcial` | cliente | pedido | empresa | | «Ver detalle» |
| No entregado (`DELIVERY_FAILED`) | `tms_entrega_fallida` | cliente | pedido | empresa | | «Ver detalle» |

- `cliente` is the receiver's first name (or the customer's name), `eta` reads «hoy entre las 14:00 y las
  15:00», `empresa` is the shipper. No template carries a price, an address, a driver or an internal id
  (ADR-029 T5).
- The button is a **dynamic URL button**: Meta stores `<your public URL>/t/{{1}}` with the template and TMS
  sends only the token as the button's parameter. The link is a fresh tracking link issued at send time
  (ADR-032 decision 5); the token is never stored.
- All templates are category `UTILITY` (order updates), language `es`. A deployment that wants `es_PE` as
  well submits them again with that language (see step 5) and sets `WHATSAPP_CLOUD_LANGUAGE=es_PE`.

## 1. Meta Business and the WhatsApp Business Account (WABA)

1. In [Meta Business Suite](https://business.facebook.com) create (or use) the shipper's business portfolio
   and complete **business verification** (legal name, tax id, website). Unverified businesses are limited
   to a small number of conversations a day.
2. In [Meta for Developers](https://developers.facebook.com) create an app of type **Business** and add the
   **WhatsApp** product. This creates a WhatsApp Business Account (WABA) linked to the portfolio.
3. Note the **WhatsApp Business Account ID** (WhatsApp > API Setup). This is `WABA_ID`.

## 2. The phone number

1. WhatsApp > API Setup > **Add phone number**: a number that is not registered in the WhatsApp consumer or
   Business app. Verify it by SMS or voice call, set the display name (Meta reviews it).
2. Note its **Phone number ID** (not the number itself). This is `WHATSAPP_CLOUD_PHONE_NUMBER_ID`.

## 3. A permanent token

The temporary token on the API Setup page expires in 24 hours. For production:

1. Business Settings > Users > **System users** > Add (role *Admin*).
2. **Assign assets**: the app (full control) and the WABA (full control).
3. **Generate new token** for the app with the permissions `whatsapp_business_messaging` and
   `whatsapp_business_management`, expiry *Never*.
4. Store it in the deployment's secret manager. This is `WHATSAPP_CLOUD_TOKEN`. Never commit it, never paste
   it in a ticket.

## 4. Decide the public URL

The button URL is fixed at approval time. It must be the **frontend's public origin**, the same value the
backend has in `TMS_PUBLIC_BASE_URL` (e.g. `https://tms.cliente.com`). Changing it later means submitting the
templates again under new names.

## 5. Submit the templates

```bash
cd docs/integrations/whatsapp-templates
WABA_ID=123456789012345 \
WHATSAPP_CLOUD_TOKEN='<from the secret manager>' \
PUBLIC_BASE_URL=https://tms.cliente.com \
./submit-templates.sh            # language es
# ./submit-templates.sh es es_PE # both languages
```

The script replaces `__PUBLIC_BASE_URL__` in each file and posts it. Each answer is Meta's JSON:
`{"id": "...", "status": "PENDING", "category": "UTILITY"}`. An error such as *"Template name already exists"*
means it was submitted before; nothing to do. To submit by hand, post the file's content (with the URL
replaced) to `https://graph.facebook.com/v21.0/<WABA_ID>/message_templates` with
`Authorization: Bearer <token>`.

## 6. Wait for approval

Usually minutes, sometimes up to 24 hours. Check in WhatsApp Manager > Message templates, or:

```bash
curl -s "https://graph.facebook.com/v21.0/$WABA_ID/message_templates?fields=name,language,status&limit=50" \
  -H "Authorization: Bearer $WHATSAPP_CLOUD_TOKEN"
```

Every `tms_*` template must be `APPROVED`. A `REJECTED` one comes with a reason; if Meta re-categorises one
as `MARKETING`, appeal it - they are order updates the customer expects. Do not edit the text to get it
through without updating `WhatsAppTemplatePack` and these files in the same change.

## 7. Configure the backend

| Variable | Value |
|---|---|
| `TMS_CUSTOMER_NOTIFICATIONS_PROVIDER` | `WHATSAPP_CLOUD` |
| `WHATSAPP_CLOUD_TOKEN` | the system user token (step 3) |
| `WHATSAPP_CLOUD_PHONE_NUMBER_ID` | the phone number id (step 2) |
| `WHATSAPP_CLOUD_LANGUAGE` | `es` (or `es_PE` if submitted in that language) |
| `WHATSAPP_CLOUD_API_URL` | optional, default `https://graph.facebook.com/v21.0` |
| `TMS_PUBLIC_BASE_URL` | the same public URL as step 4 |

Restart the backend. «Configuración › Avisos al cliente» then shows the provider as ready.

## 8. Switch the notices on

In «Avisos al cliente», for each event: enable it, tick the **WhatsApp** channel, and set *Plantilla de
WhatsApp* to the name in the table above (the screen suggests it). The text of the policy is still what the
history shows and what goes out inside the 24-hour window; outside it, the approved template's text goes,
filled with the same values. Send one order through the flow to a test phone before telling the shipper.

## Changing a template

Meta does not let an approved template's body change freely. To change wording: create the new template
under a new name (e.g. `tms_pedido_despachado_v2`) with the **same parameters in the same order**, add it to
`WhatsAppTemplatePack` in the same change, and switch the policy's template name once it is approved.
