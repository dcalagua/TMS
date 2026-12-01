# Feature switches and providers — inventory and safe defaults per environment

**Read from `backend/tms-api/src/main/resources/application.yml` and `application-prod.yml` at the
`ops/release-engineering` branch (V90), and from every `@ConditionalOnProperty` / `@Profile` in the
code.** A switch not listed here does not exist; a switch added later belongs in this table in the same
commit.

Three rules hold for every row:

1. **The code default is the safe one.** Every switch that sends something out of TMS (a message, a
   push, a webhook, a model call, a vendor poll) is `false`, `LOG` or `DISABLED` unless set. A
   deployment that forgets a variable degrades to "does not send", never to "sends somewhere wrong".
2. **Switching off is always a rollback.** Every switch below can be turned off by changing the
   environment variable and restarting (Render: *Environment* → save → the service redeploys the same
   image). None needs a build, none needs a migration, and none deletes data: queued rows stay queued
   and leave when the switch comes back on.
3. **PRD starts with the minimum.** Go-live turns on what the first customer uses, and nothing because
   "QAS has it on".

Legend: **QAS** = recommended value in QAS; **PRD (go-live)** = the value for the first production
deploy; `—` = leave unset (code default).

## 1. Switches that change behaviour

| Area | Variable | Code default | QAS | PRD (go-live) | What it does — and what turning it off costs |
|---|---|---|---|---|---|
| Profile | `SPRING_PROFILES_ACTIVE` | `local` | `prod` | `prod` | `prod`: strict JWT (https, non-loopback issuer), closed API docs, every DB value from the environment, `native` forwarded headers. **Never `prod,demo` in PRD** |
| Demo | profile `demo` + `TMS_DEMO_POSITION_SIMULATOR_ENABLED` + `..._ALLOW_ON_PRODUCTION_PROFILE` | off / `false` / `false` | only for a demo, then remove | **off** (all three) | Moves trucks on the map with invented positions. Both flags exist so it cannot start under `prod` by accident |
| Readiness | `TMS_READINESS_GROUP` | `readinessState,tenantRuntimeRole,db` | default | default | Remove `db` only if readiness flaps under pool pressure (OBSERVABILITY.md §1) |
| Metrics | `TMS_METRICS_SCRAPE_TOKEN` | empty → `/actuator/prometheus` is 404 for everybody | set (≥ 32 chars) | set, **different from QAS** | The scrape credential. Empty = no monitoring, nothing else changes |
| Metrics | `TMS_OBSERVABILITY_GAUGES_ENABLED` | `true` | `true` | `true` | Outbox/GPS gauges: a few counts a minute. Off = alerts on outbox lag go blind (`TmsOutboxGaugesMissing`) |
| Logs | `TMS_LOG_FORMAT` | empty (text) | `ecs` | `ecs` | JSON logs (prod profile only). Empty = text pattern |
| Evidence | `TMS_EVIDENCE_STORAGE_MODE` | `DISABLED` | `SUPABASE` | `SUPABASE` | POD photos, signatures, video, chat images, document reader. `DISABLED` = uploads refused with a clear error. **Never `LOCAL` on Render** (ephemeral disk) |
| Webhooks out | `TMS_WEBHOOK_SECRET_KEY` | empty | set | set (escrowed) | Without it: webhooks are not dispatched and creating a GPS connection or order connector answers 503. Not a switch to flip back and forth: it encrypts stored secrets (PRD.md §5) |
| Webhooks out | `TMS_WEBHOOK_ALLOW_INSECURE_TARGETS`, `TMS_WEBHOOK_ALLOW_PRIVATE_TARGETS` | `false` | `false` | **`false`** | SSRF guard. `true` only on a developer machine |
| Customer notices | `TMS_CUSTOMER_NOTIFICATIONS_PROVIDER` | `LOG` | `LOG` (or a sandbox number) | `LOG` until templates are approved, then `WHATSAPP_CLOUD` or `TWILIO` | `LOG` writes the message to the log and sends nothing |
| Customer notices | `TMS_CUSTOMER_NOTIFICATIONS_EMAIL_PROVIDER` | `LOG` | `LOG` | `MAILHUB` once templates exist | Email channel |
| Customer notices | `TMS_CUSTOMER_NOTIFICATIONS_DISPATCH_ENABLED` | `true` | `true` | `true` | The dispatcher. `false` = rows queue and wait (`tms_outbox_lag` grows) — the emergency stop for a provider sending wrong messages |
| Driver push | `TMS_PUSH_PROVIDER` | `LOG` | `LOG` or `FCM` | `FCM` when the Android app ships, else `LOG` | |
| Driver push | `TMS_PUSH_DISPATCH_ENABLED` | `true` | `true` | `true` | Emergency stop, as above |
| AI | `TMS_AI_ENABLED` | `false` | `true` | **`false`** until the customer signs off AI use; then `true` | Installation switch. Each company also has its own switch in Settings. Off = every AI button explains why it is disabled; nothing else changes |
| AI | `TMS_AI_DAILY_TOKEN_BUDGET` | `200000` | `2000000` | `2000000` | Per company per UTC day. `0` = no ceiling (**never in PRD**) |
| AI | `TMS_AI_PROACTIVE_ENABLED` | `false` | `true` | `false` at go-live | The 10-minute sweep raising AI alerts (no model call) |
| AI | `TMS_DELAY_RISK_FIT_ENABLED` | `false` | `true` | `false` until 30+ trips of history exist | Nightly refit of the delay-risk model (03:30) |
| Routing | `TMS_ROUTING_PROVIDER` | `GEODESIC` | `OSRM` if the OSRM host exists | `GEODESIC` unless a PRD OSRM host exists | `GEODESIC` needs nothing and never fails; `OSRM` falls back to it on error (ADR-010) |
| Geocoding | `TMS_GEOCODING_PROVIDER` | `NONE` | `NOMINATIM` | `NONE` or a self-hosted Nominatim | Public Nominatim is 1 req/s and for pilots only |
| GPS | `TMS_GPS_POLLING_ENABLED` | `false` | `true` if a vendor account is connected | `false` until a customer connects Geotab/Wialon | Polls vendor APIs; the webhook intake works either way |
| GPS | `TMS_GPS_ALLOW_INSECURE_ENDPOINTS`, `TMS_GPS_ALLOW_PRIVATE_ENDPOINTS` | `false` | `false` | **`false`** | SSRF guard |
| Connectors | `TMS_CONNECTORS_ODOO_POLLING_ENABLED` | `false` | per pilot | `false` until a customer's Odoo is connected | |
| Planning | `TMS_TENDER_WATERFALL_AUTO_ADVANCE_ENABLED` | `false` | `true` | `false` at go-live | Advances a tender to the next carrier when one does not answer |
| Finance | `TMS_ACCRUAL_SWEEP_ENABLED` | `false` | `true` | `false` until finance uses accruals | |
| Finance | `TMS_COST_ALLOCATION_SWEEP_ENABLED` | `false` | `true` | `false` until cost-to-serve is used | |
| Finance | `TMS_PE_DETRACTION_ENABLED`, `TMS_PE_RETENTION_AGENT`, `TMS_EC_IR_WITHHOLDING_ENABLED`, `TMS_EC_IVA_WITHHOLDING_ENABLED` | `true`, `false`, `true`, `false` | defaults | **confirmed in writing by the customer's accountant** (roadmap H0-5, D-06) | Tax defaults; per-company overrides exist (`settlement.tax:manage`) |
| Integration | `TMS_INTEGRATION_RETAIN_PAYLOADS` | `false` | `true` (debugging) | **`false`** | Stores partner request bodies. Personal data: off in PRD |
| Platform | `TMS_PLATFORM_M2M_ENABLED` | `false` | `true` if MasterAdmin QAS exists | `true` only with MasterAdmin PRD's public key | `/internal/platform-provisioning` (ADR-012). Off = 404 |

Commercial access (`ADR-017`, mode `SHADOW`/`ENFORCE`) and tenant suspension (`ADR-021`) are
**data, not environment variables**: they live in `tms.platform_*` tables and are changed by
MasterAdmin through the platform channel.

## 2. Providers and their credentials

Off = the provider variable at its default. Each credential is in the secrets inventory
(`docs/environments/PRD.md` §5) with its owner and rotation.

| Provider | Selected by | Credentials | Off means |
|---|---|---|---|
| Supabase Auth (JWT) | always | `TMS_SUPABASE_JWT_ISSUER_URI`, `TMS_SUPABASE_JWKS_URI` (no secret: JWKS) | — (required) |
| Supabase Storage | `TMS_EVIDENCE_STORAGE_MODE=SUPABASE` | `TMS_EVIDENCE_SUPABASE_URL`, `TMS_EVIDENCE_SUPABASE_SERVICE_KEY` | uploads refused |
| Supabase Auth admin (invitations, reset) | `TMS_INVITATION_ACCESS_URL`, `TMS_PASSWORD_RESET_REDIRECT_URL` | same service key (or `TMS_SUPABASE_SERVICE_KEY`) | invitations/reset e-mails not sent |
| MailHub (e-mail) | reset/invitations; `..._EMAIL_PROVIDER=MAILHUB` | `MAILHUB_TOKEN` | no e-mail |
| WhatsApp Cloud | `TMS_CUSTOMER_NOTIFICATIONS_PROVIDER=WHATSAPP_CLOUD` | `WHATSAPP_CLOUD_TOKEN`, `WHATSAPP_CLOUD_PHONE_NUMBER_ID` | LOG |
| Twilio | `...=TWILIO` | `TWILIO_ACCOUNT_SID`, `TWILIO_AUTH_TOKEN`, sender ids | LOG |
| Firebase Cloud Messaging | `TMS_PUSH_PROVIDER=FCM` | `TMS_PUSH_FCM_SERVICE_ACCOUNT_JSON` (or project/email/key) | LOG |
| Anthropic | `TMS_AI_ENABLED=true` | `ANTHROPIC_API_KEY` | AI disabled |
| OSRM | `TMS_ROUTING_PROVIDER=OSRM` | none (private network) — `TMS_ROUTING_OSRM_BASE_URL` | geodesic |
| Nominatim | `TMS_GEOCODING_PROVIDER=NOMINATIM` | none | manual lat/lng |
| Geotab / Wialon | per company connection + `TMS_GPS_POLLING_ENABLED` | stored encrypted per connection (`TMS_WEBHOOK_SECRET_KEY`) | no polling |
| MasterAdmin (inbound M2M) | `TMS_PLATFORM_M2M_ENABLED` | `TMS_PLATFORM_M2M_PUBLIC_KEY` (public key, ES256) | 404 |

## 3. How to change one in an emergency

1. Render → `tms-api-prd` → *Environment* → change the variable → *Save changes*. Render redeploys
   the **same image** with the new value (zero-downtime: readiness gates the new instance).
2. Confirm: `GET /api/v1/system/info` answers with the same `commit`; where a feature logs its state
   at boot (GPS polling, webhooks), the new boot log shows the new state.
3. Write it in the incident log: which variable, from what, to what, who, when.

The emergency stops, in order of how often they will be needed:
`TMS_CUSTOMER_NOTIFICATIONS_DISPATCH_ENABLED=false` (wrong messages to customers),
`TMS_AI_ENABLED=false` (cost or misbehaviour), `TMS_GPS_POLLING_ENABLED=false` (a vendor rate-limiting
us), `TMS_PUSH_DISPATCH_ENABLED=false`.
