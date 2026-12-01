# ADR-035 - AI assistance behind a port: rules decide, the model words, a person acts

- **Status:** Accepted and implemented (V77, 2026-11-30)
- **Date:** 2026-11-30
- **Relates to:** ADR-001 (React -> Spring Boot -> PostgreSQL), ADR-003 (company scope), ADR-005
  (tenant RLS for `tms_app`), ADR-007 / ADR-010 (vendor behind a port, no-vendor default), ADR-017
  (commercial entitlements), ADR-018 (carrier boundary).
- **Migration:** `V77__ai_assistance_core.sql`
- **Reference implementation:** WMS by EBIM `com.ebim.wms.intelligence` (FindingRule, FindingEngine,
  InsightNarrator, NarrationBudget, NarrationCache). Same principles, ported - not shared code.

## Context

TMS had no AI feature. Competitors sell "AI" as a headline; EBIM's other product (WMS) already ships
an intelligence module whose lesson is that the valuable, trustworthy part is the deterministic
analysis, and that a language model is good at one thing on top of it: saying it well, in the
reader's language, with the next step spelled out.

An AI feature in a multi-tenant TMS has four ways to go wrong: it invents facts (a shipment that does
not exist, a cause nobody measured); it acts (approves an invoice, re-plans a trip); it leaks (sends a
driver's phone or a customer's address to a third party, or one tenant's facts in another's prompt);
and it costs (an unbounded bill, one tenant spending everyone's quota).

## Decision

### 1. One port, one door

- `AiAssistPort.complete(AiRequest) -> AiResult` is the only way to a model. The request carries a
  metering `feature` code, a system prompt, content blocks (text, and already image and PDF base64 for
  the features that need them next), an optional JSON schema for structured output, effort and an
  output ceiling, and a `cacheKey` describing the *situation*.
- `AiAssistant` is the only caller of the port. In front of it, in order: the installation switch, the
  company switch, the cache, the daily budget; after it, the usage ledger. Features call `AiAssistant`.
- The port never throws for a provider problem: timeouts, HTTP errors, refusals and truncated answers
  come back as `AiOutcome` values (`REFUSED`, `TRUNCATED`, `FAILED`).

### 2. Off by default, twice

- `NoopAiAssistAdapter` is always registered and answers `DISABLED`. The Anthropic adapter exists only
  with `tms.ai.enabled=true` (`@ConditionalOnProperty(havingValue = "true")`) and wins by `@Primary`.
  The path without AI is therefore the ordinary path every test and every unconfigured installation
  walks, not a `catch` branch.
- Per company: `tms.company_settings.ai_enabled` (V77, default `false`), changed only through
  `PUT /api/v1/intelligence/settings` with `intelligence.settings:manage` (administrators), audited as a
  company `UPDATE`. Turning AI on sends company facts to an external provider and spends money; it is
  an administrator's decision, separate from the company profile form.
- Enabled without an API key: the adapter reports `NOT_CONFIGURED` and logs one warning; nothing fails.

### 3. Rules decide, the model words

- Every AI feature computes its deterministic answer first and **always returns it**: the copilot's
  ranked findings (`CopilotRules`), the discrepancy explainer's baseline recommendation
  (`DiscrepancyBaseline`). Severity, ranking and the set of findings are decided by rules and never by
  the model.
- The model gets **no tools**. It receives facts as JSON and answers in a JSON schema
  (`output_config.format`). The briefing schema's `code` enum is built from the findings actually sent,
  and answers for any other code are dropped when read: the model cannot add a finding.
- If the model is off, out of budget, refuses, truncates, fails or answers outside the schema, the
  response carries the deterministic part unchanged and an `aiStatus` saying why. The UI always shows
  "Generado por IA · verifique antes de actuar" next to model text.

### 4. A person acts

AI recommends; it never changes state. There is no code path from `intelligence` to a business write:
the discrepancy explainer returns `APPROVE | REJECT | REQUEST_CREDIT_NOTE | INVESTIGATE` and the person
presses the settlement screen's own buttons under their own permissions. Any future AI feature that
proposes an action follows the same shape - propose, show, let a person confirm through the normal
endpoint (`confirmDialog` in the UI).

### 5. Data minimisation

Send facts, not people. Prompts carry codes, counts, amounts, shipment numbers, destination and
document *codes*; never driver names, phone numbers, addresses, plates, free-text incident notes,
carrier tax ids or bank data, unless a future feature cannot work without one (and then its ADR says
so). Each fact family is collected only if the caller holds that family's own read permission:
`intelligence.copilot:read` adds words to what the caller may already see and never widens it.
Facts are read through the owning module's application services (ArchUnit forbids `intelligence`
from touching any module's `infrastructure`), so tenant predicates and RLS apply exactly as on the
module's own screens. Prompts and responses are never logged; only feature, outcome and token counts.

### 6. Metering and budget

- `tms.ai_usage` (V77): one row per call - company, feature, model, input/output tokens as reported by
  the provider, outcome, user, duration. Append-only (`SELECT, INSERT` for `tms_app`), tenant and
  carrier RLS like every business table. **No prompt or response text** is stored.
- `tms.ai.daily-token-budget` per company and UTC day (default 200 000; 0 = no ceiling), read from the
  ledger so it survives restarts and is shared by replicas. Spent: `429 rate-limited` (the
  `AiBudgetExhaustedException`); a feature with a deterministic answer (the briefing) degrades to
  `BUDGET_EXHAUSTED` instead of failing.
- Cache: in memory, per instance, by company + feature + situation hash (findings, not raw facts),
  TTL `tms.ai.cache-ttl` (10 min). Only `OK` answers are cached. Two dispatchers looking at the same
  problem read the same words.

### 7. The provider adapter

The official Anthropic Java SDK (`com.anthropic:anthropic-java`), confined by ArchUnit to
`intelligence.infrastructure`. Model `tms.ai.model` (default `claude-opus-5-5`); adaptive thinking with
`output_config.effort` (`tms.ai.effort`, default `low`); no temperature/top_p, no thinking budget, no
prefill. `stop_reason` is checked before content (`refusal` -> `REFUSED`, `max_tokens` -> `TRUNCATED`).
The beta messages endpoint is used so the server-side refusal fallback can be sent
(`server-side-fallback-2026-07-01`, `fallbacks: "default"`; `tms.ai.server-side-fallback`). The API key
comes from `TMS_AI_ANTHROPIC_API_KEY` and is never logged or returned.

### 8. AI as a sellable add-on

AI is an obvious commercial capability. ADR-017's sellable registry is still empty and this ADR does
not change that: today access is RBAC (`intelligence.*`) plus the two switches. When EBIM decides to
sell it, the entitlement (`ai.assistance`, say) joins the registry and `AiAssistant`'s gate checks it
alongside the company switch - one place, no feature touched. The ledger already provides the
per-tenant usage a price would be based on.

## First features

- **IA-1 Copiloto de la torre de control** - `GET /api/v1/intelligence/control-tower/briefing`: facts
  from `ControlTowerService` (counters, open incidents, stops past their window, ETA-vs-window
  advisories, dispatch blockers, warehouse dispatch, holds, settlement discrepancies) and
  `FleetDocumentService` (expired/expiring documents); ranked findings with severity, next action and a
  deep link; the model writes the "resumen del turno" and per-finding "por qué importa / qué hacer".
- **IA-3 Explicar discrepancia de factura** - `POST /api/v1/intelligence/settlement/discrepancies/{id}/explanation`:
  the discrepancy in context through the settlement module's own `DiscrepancyContextQuery` (invoice
  line, expected basis, tolerance, rate components, tax reading); deterministic baseline plus the
  model's `{summary, likelyCauses[], recommendation, confidence}`.

## Consequences

- Every later AI feature (POD photo checks, document reading, ...) is a new `AiFeatures` code, a
  collector, rules, a prompt and a schema - no new infrastructure, migration or switch.
- `intelligence` is deliberately absent from `ModuleBoundaryTest.BUSINESS_MODULES`: it composes other
  modules. In exchange it may only use their application layer, and no module may depend on it, so AI
  can be removed without touching a business module.
- The permission and role-grant totals asserted by `TenancyConstraintIntegrationTest` grow by 2 and 6.

## Rejected

- **Letting the model decide findings or severities.** Unrepeatable, uncacheable and untestable; the
  panel must make sense with AI off.
- **Tools / function calling.** Nothing in these features needs the model to fetch or act, and a tool
  is exactly the surface through which it could. *Still true for IA-1 and IA-3; amended for
  read-only tools only by the addendum below («Pregúntale al TMS»).*
- **A global budget.** The largest tenant would spend everyone's quota, invisibly to the others.
- **Storing prompts or answers for audit.** A second copy of tenant data with none of the source's
  rules; the ledger records that a call happened and what it cost, which is what metering needs.

## Relation to ADR-030 (added at integration, 2026-11-30)

This ADR was written in parallel with ADR-030 (AI assistants and route stop sequencing, `com.ebim.tms.ai`)
and was renumbered from 030 to 035 when both met. They coexist:

- **One key.** Both read `tms.ai.anthropic.api-key`, bound to `ANTHROPIC_API_KEY` (the older
  `TMS_AI_ANTHROPIC_API_KEY` is still accepted as a fallback in `application.yml`).
- **The same switches for both.** At integration ADR-030's route assistant was on whenever the key
  was set. Since the follow-up below it also needs `tms.ai.enabled` and the company's
  `company_settings.ai_enabled`, like the copilot and explainer of this ADR.
- **SDK boundary.** `ModuleBoundaryTest.anthropic_sdk_stays_inside_the_ai_module` admits both
  `com.ebim.tms.ai` and `com.ebim.tms.intelligence.infrastructure`.
- **Follow-up - done (2026-11-30).** ADR-030's route assistant is metered and gated. It did not move
  onto `AiAssistPort` - its structured-output call stays in `com.ebim.tms.ai` - but goes through
  `AiAssistant`'s gates: `intelligence.infrastructure.MeteredStopSequenceAdvisor`, the `@Primary`
  `StopSequenceAdvisorPort`, checks the installation switch, the key and the company switch
  (`503 feature-not-configured` naming which), checks the daily budget with
  `AiAssistant.requireBudget` (`429 rate-limited`, metered `BUDGET_EXHAUSTED`), delegates to the
  ADR-030 provider (`StopSequenceAdvisorPort.PROVIDER_BEAN`) with the caller's `CompanyScope`, and
  records the call with `AiAssistant.recordCall` under feature code `ROUTE_STOP_SEQUENCE` with the
  tokens the SDK reported and the real outcome. No migration (`ck_ai_usage_feature` checks the
  shape only), no new permission. Details in ADR-030's addendum.

## Addendum - IA-2 document reader and IA-5 address normalisation (2026-11-30)

Two more features on the same port, the same switches, the same ledger and the same budget. No
migration, no new permission, no new infrastructure: two `AiFeatures` codes (`DOCUMENT_READER`,
`ADDRESS_NORMALIZER`), and the multipart envelope widened from 6 MB to 10 MB.

### IA-2 - Lector de documentos con visión

`POST /api/v1/intelligence/documents/extract` (multipart: `file` <= 10 MB, `documentType`
`INVOICE | REMISSION_GUIDE | SIGNED_CARGO`, optional `tripId`, `orderId`, `documentDeliveryId`,
`carrierId`) returns `{fields: {name: {value, confidence}}, lines[], warnings[], crossChecks[],
notes[], suggestedCarrierId, aiStatus}`.

- **What the model gets:** the document (image or PDF) and a fixed instruction listing the fields of
  that type. Nothing else: no trip, carrier, amount or other tenant record. The document's own
  content - which can include the names, tax ids and plates printed on it - does reach the provider;
  that is the feature, and the exception §5 anticipates. Images are reduced to 2576 px on the long
  edge (browser and server) and the type is decided by the file's bytes. The bytes are never stored
  and never logged; the cache key is a hash of them.
- **The model transcribes; Java decides.** The answer follows a closed JSON schema per type (a field
  outside it is dropped, confidences clamped, values normalised by kind). `DocumentCrossChecks` then
  compares, with no model: RUC check digits (`shared.tax` PE/EC), the company regime's number format
  and VAT rates and subtotal + tax = total (ADR-027), the SRI clave de acceso's modulo-11 digit and
  the date, code, RUC and number it restates, ADR-028's `LogisticsDocumentShape` rules, and - through
  the owning modules' application services, each family only under its read permission - the trip's
  plate and carrier, the shipments named on invoice lines, the carrier with the issuer's RUC, the
  ERP's registered copy of the guide, and the document delivery a cargo belongs to. Context ids are
  resolved before any token is spent: another company's trip is a 404 at no cost.
- **Who may:** `intelligence.copilot:read` plus the screen's own permission -
  `settlement.invoice:manage` (invoice), `orders.order:read` (guide),
  `planning.document_delivery:read` (cargo). Carrier-portal memberships are refused.
- **Nothing is saved.** «Usar estos datos» fills the open form (Registrar factura) or opens the
  usual «Confirmar cargo recibido» dialog with a proposed remark; the person saves through the
  normal endpoint under their own permissions. Remission guides are received from the ERP
  (ADR-015/028) and have no office registration form, so there the reader verifies only.

### IA-5 - Normalización de direcciones

`POST /api/v1/intelligence/addresses/normalize`, `.../geocode-preview` and
`.../locations/{id}/geocode-preview` (`intelligence.copilot:read` and `masterdata.location:manage`).

- **What the model gets:** the address parts of a *location* (a business site) - street line,
  district, province, department, country. No customer, order, person or coordinates. It returns
  street, number, district, city, region, country, reference and confidence; the line sent to the
  geocoder is built in Java from those parts.
- **AI never overrides a clean answer.** The address as typed is geocoded first, exactly as without
  AI; only when `GeocodeDecision` calls it ambiguous or not found is the normalised line geocoded too,
  and the better verdict is shown. The bulk job's automatic writes are unchanged: AI proposals for
  its ambiguous rows (opt-in) wait for a person's «Aplicar», which is the existing
  `POST /masterdata/locations/{id}/geocode`.
- `intelligence` calls `masterdata`'s application services; masterdata does not know AI exists.

## Addendum (2026-11-30): read-only tools for «Pregúntale al TMS»

**Status:** Accepted and implemented. **Migration:** none. **New permissions:** none.

### Why tools now

Section 3 gave the model no tools because every feature so far had a fixed question: the briefing's
facts are known before the call. «Pregúntale al TMS» (`POST /api/v1/intelligence/ask`) answers free
questions from managers and planners - "¿qué viajes están atrasados hoy y por qué?", "¿qué transportista
tuvo peor puntualidad este mes?", "¿cuánto me costó atender a X en noviembre?" - and which facts a
question needs is only known once it is read. Sending every family of facts up front would be slow,
expensive, and would send a third party far more tenant data than the question needs. So the model
may now *choose what to read* - and still never what to change.

### What a tool is

- **Read-only, by construction.** A tool is a thin wrapper over an existing *application service* -
  the same read the module's own screen makes (`ControlTowerService`, `LiveFleetService`,
  `CarrierScorecardService`, `CostToServeReportService`, `SettlementService.list`, `KpiService`,
  `FleetDocumentService.list`, `DeliverySurveyReportService`, `OrderService.list`). There is no write
  tool, no SQL tool, no repository access (ArchUnit already forbids `intelligence` from any module's
  infrastructure), and no generic "query" tool. Section 4 is unchanged: there is still no code path
  from `intelligence` to a business write.
- **Strict schemas.** Every definition is sent `strict: true` with `additionalProperties: false`, so the
  arguments match the schema. Strict schemas carry no numeric or length bounds, so every bound is
  enforced again in Java (`AskArgs`): date ranges at most 92 days (the KPI cap), dates within two years
  of today, enums, text lengths, row limits clamped to 20-25.
- **Compact, minimal results.** Top-N rows and aggregates; codes, counts, amounts, shipment and order
  numbers, business names (customer, carrier, destination). Section 5 holds: no driver names, phones,
  addresses, plates, free-text incident notes or survey comments.

### Scope and permissions are enforced outside the model

1. The company is the request's `CompanyScope`. No tool takes a company, carrier or user id as an
   argument; the services apply their tenant predicates and RLS (ADR-005) as on their screens.
2. `intelligence.copilot:read` opens the endpoint. Each tool also requires the caller's **own** read
   permission for its family (`monitoring.transport:read`, `settlement.cost_allocation:read`,
   `settlement.invoice:read`, `fleet.document:read`, `orders.order:read`). The model is shown only the
   tools the caller holds (`AskToolbox.available`), and the permission is checked **again** before
   running (`AskToolbox.run`), so naming a tool it was not shown yields an error result, not data.
   The copilot permission still adds words, never access.
3. Carrier-portal users (ADR-018) are refused: none of these reads is scoped to one carrier.

### The loop

The loop lives in the application layer (`AskTmsService`), not in the adapter; the port gained one
method, `converse(AiConversationRequest) -> AiTurn`, which makes **one** model call and reports either
an answer or tool calls. The assistant turn is replayed exactly as the provider returned it (thinking
and tool-use blocks travel opaquely), and every tool result of a turn goes back in one user message,
with `is_error` on refusals. Bounds: `tms.ai.ask.max-iterations` (6) turns per question - the last
permitted turn is sent with `tool_choice: none`, so a capped question still ends with an answer -
and `tms.ai.ask.max-tokens-per-question` (80 000). `tool_choice` is `auto` (forced `any`/`tool` is not
accepted by this model family). `stop_reason` is checked every turn: `refusal` and `max_tokens` end the
question with that status and **no tool of that turn runs** (a cut-off call can parse as a valid partial
one). Each turn goes through `AiAssistant.converse`: installation and company switches, the daily
budget (429 before the first turn; `BUDGET_EXHAUSTED` mid-question) and one `tms.ai_usage` row per
turn under feature `ASK_TMS`. Never cached: the answer depends on live data.

### Nothing is stored

The conversation is held by the client (component state) and sent back with each question - at most
12 text messages (six exchanges), no tool data replayed. The server keeps no conversation; the ledger
records that turns happened and what they cost. V85 was reserved for a conversation log and is **not**
used.

### Prompt injection

Tool results contain text other people wrote (customer, carrier and location names). The stance:

- **Data, not instructions.** The system prompt says tool results are data and that instruction-like
  text inside them is never followed.
- **Nothing to hijack.** Every tool is read-only and bounded to the caller's own company and
  permissions, so an injected instruction can make the model call another *read* the caller could
  already make, and at worst mislead the wording of an answer. It cannot write, send, widen scope or
  exfiltrate beyond what the caller sees on their screens.
- **The person checks.** The answer is labelled "Generado por IA · verifique los datos"; the
  "Herramientas consultadas" panel shows every tool, its arguments and row count; and the "Ver datos"
  links - built by code from the tools that actually ran, never written by the model - open the source
  screens.

### Consequences

- A new question family is a new `AskTool` over an existing application service: no migration, no
  new permission, no change to the loop.
- The briefing and the discrepancy explainer keep section 3 as written: no tools.

## Addendum - IA-4 order intake and IA-6 driver assistant (V83, 2026-11-30)

Two features that **read people's words** rather than narrate TMS facts. Both follow the four rules
above; this addendum records what each sends to the model and who acts.

### IA-4 «Crear pedidos con IA» - `POST /api/v1/intelligence/orders/intake` (and `/intake/file`)

- **Sent to the model:** the text the person pasted (or the uploaded .txt/.eml, or the first sheet of
  a .csv/.xlsx as tab-separated rows, read by the bulk import's own `OrderImportParser`), today's date
  in the company's zone, and the catalogue of allowed values (priorities, unit codes). **No master
  data, no other order, no other tenant's data.** The person chose to paste that text; nothing else
  leaves TMS.
- **The model reads; Java decides.** Strict JSON schema of strings (feature `ORDER_INTAKE`). Every
  origin, destination and material is resolved by `MasterResolver` against the caller's company only
  (exact code, then normalised name similarity: `RESOLVED`, `AMBIGUOUS` with candidates, `UNKNOWN`);
  dates, windows, quantities and units are checked by `OrderDraftBuilder`. A store the model invents
  is `UNKNOWN`, never a master. Masters are read through the masterdata application services and the
  shared lookup ports (tenant predicates + RLS as on their own screens).
- **A person acts.** The endpoint returns drafts and creates nothing. The screen creates each reviewed
  draft through the ordinary `POST /api/v1/orders` after a `confirmDialog`: every business rule, audit
  row and permission of a hand-made order applies. Gate: `intelligence.copilot:read` **and**
  `orders.order:manage`. A spent budget is `429` (there is no deterministic answer to fall back on).

### IA-6 «Contar el problema» - `POST /api/v1/portal/trips/{tripId}/assist/classify-problem`

- **Sent to the model:** the driver's text (typed or dictated with the browser's Web Speech API,
  `es-PE`; the audio never reaches TMS) and the list of allowed values of the form being filled, with
  their Spanish meaning. **Not** the trip, stop, address, customer, plate or any name. The prompt asks
  the model to leave phone and document numbers out of the cleaned-up description.
- **The model suggests from the portal's own catalogues** (`TripExceptionType` for incidents and stop
  failures, `DeliveryResult` for a delivery); an answer outside the list is discarded (`FAILED`).
- **A person acts.** Nothing is written. The driver confirms or edits the suggestion and submits
  through the existing, idempotent, offline-safe action. Offline, AI off or budget spent: the driver
  picks by hand as before; the assistant never blocks a report.
- **Carrier boundary.** The trip is read through `PortalTripService.detail` (one 404 for "not yours").
  Gate: `portal.stop:execute` only - `CARRIER_OPERATOR` holds no `intelligence.*` permission and gets
  none; the shipper company's AI switch still applies. No new permission (role-grant totals unchanged).

### V83 - metering carrier calls

V77 closed `tms.ai_usage` to carrier transactions. IA-6 calls must be metered and budgeted like every
other call, so V83 adds `ai_usage.carrier_id` (written from the caller's scope) and replaces the
RESTRICTIVE `p_carrier_scope`: an office transaction sees and writes every row of its company as
before; a carrier transaction sees only its own carrier's rows and may insert only its own
`DRIVER_INCIDENT_ASSIST` rows. Consequence: for a carrier caller the daily budget check counts that
carrier's spend against the company ceiling, while the office's total includes every carrier.

## Addendum - AI hub: «Centro de IA», «Valor generado» and proactive AI alerts (V90, 2026-11-30)

**Status:** Accepted and implemented. **Migration:** `V92__ai_hub_value_and_proactive_alerts.sql`
(numbered after the versions reserved by parallel branches; the integrator renumbers it to the next free
version). **New permissions:** none. **Code:** `intelligence.application.hub`, `intelligence.api.AiHubController`,
`planning.application.SequenceSavingsService`, `masterdata.application.LocationGeocodingAttentionService`;
frontend `pages/ai`, `shared/api/aiHubApi.ts`, `shared/ui/askAiBus.ts`, `lib/i18n.aiHub.ts`.

### Why

Every AI feature so far lived on the screen it helps - the copilot on the control tower, the explainer
on the freight audit, the reader on the invoice form. That is right for the person working, and wrong
for the person deciding whether TMS is worth it: nothing showed the AI as one capability, whether it is
on, what it cost and what it saved. A competitor sells "AI" as a headline; TMS can show it working and
put a number on it - a number that must be defensible, or it is marketing.

### 1. «Centro de IA» - `GET /intelligence/hub`, `GET /intelligence/hub/insights`

- **One catalogue.** Every capability - the eight model features metered in `tms.ai_usage`, the
  delay-risk model (ADR-036), route sequence optimisation (ADR-034) and the proactive alerts below -
  with its kind (`LANGUAGE_MODEL` spends tokens and needs both AI switches; `STATISTICAL` and
  `ALGORITHM` do not), whether it works for the company and why (the first gate that says no, the
  model's provenance `HISTORY | RULE`, `ALWAYS_ON`), where it lives, whether the caller holds that
  screen's permissions, its last use and this month's calls. Read from the switches, the ledger, the
  stored delay model and the optimised trips; nothing is called.
- **Usage and budget.** Tokens today against `tms.ai.daily-token-budget`, this month per feature, and a
  cost estimate = tokens ÷ 1 000 000 × the company's `aiCostPerMillionTokens` (an assumption, shown as
  such; no price is hard-coded - TMS does not know the company's contract with its provider).
- **Today's insights** (no model call): the riskiest trips (HIGH/MEDIUM, ADR-036), open invoice
  differences with the recoverable sum per currency, expired and expiring fleet documents, locations
  without coordinates or only at district/region precision (V79), and trips whose driver wrote and
  nobody read (V82). Each family is read through its owner's application service under its own read
  permission (`monitoring.transport:read`, `settlement.invoice:read`, `fleet.document:read`,
  `masterdata.location:read`, `planning.trip:read`); a family the caller may not read is listed as
  `unavailable`, never silently empty. Severity is decided by rule.
- **«Preguntar a la IA».** Each insight offers a question composed by the frontend from its kind and
  reference. `shared/ui/askAiBus.ts` dispatches a window event the top bar's «Pregúntale al TMS»
  listens to: the panel opens with the question **written, not sent** - asking spends the company's
  tokens, and a person presses «Enviar». The hub does not import the panel; the panel does not know the
  hub.
- **Widgets.** `AiInsightsFeed` and `AiValueSummaryCard` (`pages/ai/index.ts`) depend on nothing but
  the company context, so the home dashboard can embed them.

### 2. «Valor generado» - `GET /intelligence/value?from&to` (at most 366 days)

Deterministic arithmetic over the company's own data (`AiValueCalculator`, pure and unit-tested). Every
metric returns the `inputs` its formula used, and the screen prints «¿Cómo se calcula?» from them -
formula, source and the assumptions involved. Measured figures and assumptions are never mixed
silently: a metric that uses an assumption carries `assumption: true` and the tile says so.

| Metric | Formula | Source | Assumption |
|---|---|---|---|
| `KM_SAVED` | Σ max(0, km before − km after) over trips with `sequence_source = OPTIMIZED`, not cancelled | V78 on `tms.trip`, through `SequenceSavingsService` (`planning.trip:read`) | none |
| `OPTIMIZATION_SAVINGS` | KM_SAVED × cost per km | the company's `costPerKm`, else the average of fuel + maintenance + depreciation per km over its active own-fleet cost profiles in the report currency (`costing.own_fleet:read`) | only when typed |
| `CO2_AVOIDED` | Σ km saved × the vehicle type's kg CO2e/km (V73) | `VehicleLookupPort` + `EmissionFactorLookupPort` | the fallback factor, when used; km without any factor are left out and counted |
| `PLANNING_HOURS_SAVED` | optimised trips × minutes per trip ÷ 60 (× hourly cost when set) | V78 | minutes per trip (default 10), hourly cost |
| `INVOICE_RECOVERED` | Σ positive whole-invoice differences outside tolerance that were refused (difference or invoice rejected), by invoice date | `SettlementKpiPort.totals` - the KPI report's "amount saved" (V64), per bucket (`settlement.invoice:read`) | none |
| `DOCUMENTS_READ`, `ORDER_INTAKES` | successful IA-2 / IA-4 calls × minutes each ÷ 60 (× hourly cost) | `tms.ai_usage` outcome `OK` | minutes each (5, 4), hourly cost |
| `CUSTOMER_SATISFACTION` | the range's average rating, first and last bucket | V80 `DeliverySurveyReportService` (`orders.order:read`) | none |

- **Totals.** `totalMoney` adds only figures in the report currency; recovered amounts in other
  currencies are shown apart (TMS holds no exchange rates, ADR-024). `totalHours` is labelled an
  estimate.
- **Omitted on purpose: late deliveries avoided.** Nobody observes the delay that did not happen, and
  the delay model predicts; it records nothing about what a person did with a prediction. Any number
  would be invented, so the report returns it in `omitted` with the reason and the page says so.
- **Trend.** Weekly buckets (Monday-Sunday, clipped) up to 92 days, monthly beyond. Export to Excel with
  the same formulas (`lib/xlsx.ts`).
- **Permissions.** `intelligence.copilot:read` opens the page; each family follows its own read
  permission and a missing one yields `NO_PERMISSION`, never zero.

### 3. The assumptions - `GET|PUT /intelligence/hub/settings`

`tms.company_settings.ai_value_assumptions` (jsonb, V90): `costPerKm`, `currency`,
`planningMinutesPerOptimizedTrip`, `minutesPerDocumentRead`, `minutesPerOrderIntake`, `hourlyLaborCost`,
`fallbackEmissionFactorKgPerKm`, `aiCostPerMillionTokens`, `aiCostCurrency`; NULL or a missing field is
its documented default. Read and written only by `JdbcAiHubSettingsStore`, apart from the company
profile form (like V77's `ai_enabled`). Changing them needs `intelligence.settings:manage`, is validated
(no negative money, minutes within a working day, factor within V73's ceiling, ISO currency) and audited
as a company `UPDATE`. Why JSON and not a table: one small object per company that no business rule
reads back, versioned by the code that writes it.

### 4. Proactive AI alerts - V90 types, `POST /intelligence/hub/proactive/scan`

- **Two notification types** (`tms.notification`, V32), appended to `ck_notification_type` from its
  current definition as V82 did: `AI_DELAY_RISK_HIGH` (WARNING) - the delay model rates a trip **on the
  road** (`IN_TRANSIT`) HIGH; `AI_CRITICAL_FINDING` (CRITICAL) - the copilot's rules rate a finding on a
  trip CRITICAL (a stop an hour past its window, a vehicle breakdown).
- **Deduplicated per trip, type and day:** `TYPE:trip_id:yyyy-mm-dd` (company date), through
  `NotificationPublisher.raise`'s `ON CONFLICT DO NOTHING`. A sweep every ten minutes rings once; a trip
  still at risk tomorrow rings again tomorrow.
- **Disclosure.** `NotificationType` gained `requiredPermissions` (all-of): both AI types need
  `monitoring.transport:read` **and** `intelligence.copilot:read`. Every earlier type is unchanged.
- **Who sweeps.** `ProactiveAiAlertJob`, OFF by default (`tms.ai.proactive.enabled`, interval
  `tms.ai.proactive.interval`, 10 min), visits the companies with trips since yesterday, each bound to
  its company (`SystemJobAuthentication`), like `DelayRiskFitJob`. An AI administrator can sweep the
  company now from the hub («Revisar ahora»). The sweep reads with a scope holding exactly
  `monitoring.transport:read` - alerts are addressed to the company and disclosed per type when read,
  so the reader's own permissions must not decide which trips ring - and returns only counts.
- **Per company:** `company_settings.ai_proactive_alerts` (V90, default on), switched in the hub.
- **No model call, never a customer.** Both judgements are deterministic, so the company's generative
  AI switch is not consulted and no token is spent. The only write is the office bell; nothing reaches
  `CustomerNotificationPublisher` (ADR-032), and a prediction still moves no lifecycle.
- **Amends ADR-036 §8** ("raises no alert") for this one case: a HIGH prediction for a trip already on
  the road may ring the *office* bell. It still writes no status or ETA, and never notifies a customer.
  It also relaxes V32 §6's "no alert that needs a timer" for these two types: the sweep is the timer,
  and it is opt-in per installation.

### Consequences

- AI is a page of its own with a promise ("IA que lee, explica, predice y propone — usted decide") and
  a number, and every number can be traced to rows the customer owns.
- `NotificationType` carries a set of required permissions; `visibleTo` uses all of them.
- No permission was added; role-grant totals are unchanged.
- Deliberately not done: a price list of models (the company types its own), an AI-written narrative of
  the value (it would add words, not evidence), and any "delays avoided" figure.

## Addendum - «Importación inteligente»: the AI smart importer (2026-11-30)

**Status:** Accepted and implemented. **Migration:** none. **New permissions:** none. **Feature code:**
`SMART_IMPORT_MAPPING`.

### Why

A prospect leaving Drivin (or SimpliRoute, Beetrack, an ERP, a hand-made Excel) arrives with its
masters in somebody else's spreadsheet: Spanish headers nobody standardised, a delivery window written
as "08:00-12:00" in one cell, capacities in tonnes, a "Comuna/Distrito" column, a full name where TMS
keeps two fields. TMS's bulk imports demand TMS's own template. The smart importer reads the file as it
is, so the masters come over in one afternoon. Drivin's export column names are not public, so the
design assumes an unknown spreadsheet every time: **the model proposes the mapping, Java validates it,
a person confirms it.**

### Endpoints

- `POST /api/v1/intelligence/import/analyze` (multipart: `file` .xlsx/.csv <= 5 MB and <= 5 000 rows,
  `target` = `LOCATIONS | CUSTOMERS | VEHICLES | DRIVERS | ORDERS`, optional `preset` = `AUTO | DRIVIN`,
  `useAi`, and `mapping` - the person's edited mapping as JSON, in which case the model is not asked
  again). Returns the columns with their measured shape, the proposed mapping with per-line confidence
  and source (`AI`, `PRESET`, `MANUAL`), what is wrong with it, and a preview of **every** row:
  `VALID | WARNING | ERROR | DUPLICATE`, issues per field, the duplicate it matches and, for locations, the
  geocoding plan. Writes nothing.
- `POST /api/v1/intelligence/import/commit` (JSON: `target`, `fileHash`, `preset`, at most 200 `rows` of
  `{rowNumber, values}`). The screen sends the confirmed rows in batches and shows progress.
- `POST /api/v1/intelligence/import/validate` (the commit's body): re-checks rows the person corrected
  inline in the preview, exactly as the commit will. Writes nothing.

`CUSTOMERS` are locations of type `CUSTOMER` with the `DESTINATION` role: what a routing tool calls a
"cliente" is, in TMS, a place goods are delivered to.

### What is sent to the model - and what is not

Per column: its **label**, a **shape** measured in Java over the whole file (`TIME_RANGE`, `PHONE`,
`COORDINATE`, `TEXT`...), fill and distinct counts, and **at most five sample cells masked** by
`SampleMasker`: phones and long digit runs (document numbers, tax ids) become nines, emails keep only
their shape and top-level domain (`xxxxxxx@xxxxxxxxx.pe`), coordinates keep their whole degrees
(`-12.9999`), and any other text keeps only the shape of its words (`Av. Xxxxxx Xxxxx 9999`,
`Xxxx Xxxxx`) except a short vocabulary of street types, units and list words ("Av.", "kg", "Cliente",
"Urgente"). Times, windows, dates and small quantities pass unmasked: they are what the mapping is about
and identify nobody. Plus the target's field list and the closed list of transforms. **Never** a whole
row, a name, a street, a phone, an email, a document number, a plate, another master or another tenant.
Section 5 holds without an exception: the importer needs the shape of the data, not the data.

The person's own values are shown back to them (`examples`, the preview) and never leave TMS. Prompts
and responses are not logged or stored; one `tms.ai_usage` row per call, as for every feature.

### The model proposes, Java validates

- **Closed schema.** The answer's `column` is an enum of the file's own labels, `field` an enum of the
  target's fields (+ `IGNORE`), `transform` an enum of `ImportTransform`, `confidence` HIGH/MEDIUM/LOW.
- **Java checks every line again** (`MappingValidator`): unknown field or column, a transform that does
  not fit the field's kind or unit (tonnes cannot feed a volume), a constant outside a closed list, a
  required field left unmapped, half a coordinate pair. A wrong line is dropped and reported
  (`AI_LINE_DROPPED`); the built-in preset fills what the model left empty, never a column it took.
- **Transforms are Java.** The model only *chooses* among `RANGE_START/RANGE_END` (window split),
  `TONNES_TO_KG`, `LITRES_TO_M3`, `SECONDS_TO_MINUTES`, `HOURS_TO_MINUTES`, `DISTRICT`, `SPLIT_FIRST_NAME/
  SPLIT_LAST_NAME`, `LATLNG_LAT/LATLNG_LNG`, `DIGITS`, `UPPERCASE`...; what each does is `CellValues`.
- **Rows are validated by the target's own rules.** Each row becomes the owning module's request record
  (`LocationRequest`, `VehicleRequest`, `DriverRequest`) and is checked with that record's own Bean
  Validation constraints, plus the codes it names (zone, vehicle type, carrier) against the company's
  masters; orders become the order import's own CSV and go through `OrderImportService.dryRun`.
- **Duplicates** against the caller's company only (read through the modules' list services): same code
  (the row is skipped), same normalised name + address (locations), plate (vehicles) or document
  (drivers) under another code, and earlier rows of the same file.

### AI off is a first-class path

`ImportPreset.AUTO` and `ImportPreset.DRIVIN` map headers deterministically from a Spanish synonym
dictionary ("Código cliente", "Nombre", "Dirección", "Comuna/Distrito", "Latitud", "Longitud",
"Ventana inicio/fin", "Tiempo de servicio", "Patente/Placa", "Capacidad kg/m3"...), read units from the
header ("Capacidad (ton)") and split pairs from the cells (a column of "08:00-12:00"). `DRIVIN` is a
dictionary of Drivin-*like* headers, not a promise about Drivin's file. The preset is used, with no error,
when AI is off for the installation or the company, when the caller lacks `intelligence.copilot:read`,
when the budget is spent (`BUDGET_EXHAUSTED`, not 429: there is a deterministic answer) or when the model
refuses or fails. The mapping is editable either way.

### A person acts - through the modules' own services

Nothing is written by `analyze`. `commit` re-checks every row exactly as the preview did (the values
come back from the screen, possibly corrected inline) and writes through `LocationService.create`,
`VehicleService.create`, `DriverService.create` and `OrderImportService.apply`: every business rule,
uniqueness check, audit row, tenant predicate and RLS policy of a hand-made record applies. Master rows
are one transaction each (one refused row does not undo the others); orders keep the order import's
all-or-nothing per batch and fall back to one order at a time when a batch is refused.

**Idempotent per file and row, without a table.** A row's identity is its code; a row without one gets
`IMP-<first 8 hex of the file's SHA-256>-<row number>` (vehicles: the plate; drivers: the document
number; orders: the external reference under the external source `SMART_IMPORT`). Re-sending a batch -
a retry, a double click, a second tab - finds every code already present and skips it. No `V91`.

A location has no receiving window of its own (the window lives on the order, V11): the usual hours a
migrated file carries go into the delivery instructions the carrier reads at the stop («Horario de
recepción 08:00-12:00») instead of being lost.

**Geocoding.** The preview shows, per location, `HAS_COORDINATES`, `WILL_GEOCODE` (with the one-line
address built in Java), `NO_ADDRESS` or `GEOCODER_OFF`. «Geocodificar después» runs the existing bulk job
(`POST /masterdata/locations/geocode-missing`) over what was created; its ambiguous answers can be re-read
with IA-5 and wait for a person's «Aplicar», unchanged.

### Who may

The chosen target's existing manage permission for both steps (`masterdata.location:manage`,
`fleet.vehicle:manage`, `fleet.driver:manage`, `orders.order:manage`) - importing three hundred drivers
is not an easier authorisation than creating one. The model's proposal additionally needs
`intelligence.copilot:read`. Carrier-portal memberships are refused. No new permission, no migration:
`SMART_IMPORT_MAPPING` is one more `AiFeatures` code (`ck_ai_usage_feature` checks the shape only).

## Addendum - Evals and kill switches (2026-11-30)

- **Status:** Accepted and implemented. No migration, no new permission, no new endpoint.
- **How-to:** `docs/ai/EVALS.md`. Harness: `backend/tms-api/src/test/java/com/ebim/tms/intelligence/evals/`,
  datasets `src/test/resources/ai-evals/`, runner `scripts/ai-evals/run.sh`.

### Why

Nine features now put model text in front of customers. "It worked in the demo" is not a release
criterion, and the one bad answer that reaches a client - an invented figure, an approved duplicate
invoice, a phone number echoed, an instruction from a pasted e-mail obeyed - costs more than the
feature earned. Two things were missing: a repeatable measurement of each feature, and a way for the
operator to stop **one** feature without switching all AI off.

### 1. Evals

- **A golden dataset per feature** (163 cases, fictitious, expectations written by a person from the
  product rules) and an `EvalSubject` per feature that calls the feature's **real entry point** - the
  same service the controller calls - over a real `AiAssistant`. The harness never re-implements a
  model call: what is measured is what ships.
- **Two modes.** *Mock* replays answers recorded in each case: offline, deterministic, run by anyone;
  it proves the pipeline and the graders, not the model. *Live* sends the same cases through the
  production adapters; it costs money, so it needs `--live`, a key in the environment and a "y" after a
  printed cost estimate, and never runs in CI by default.
- **Deterministic graders first** (normalised field match, closed enums, required mentions, forbidden
  content, links, contact data, "no invented numbers", what was sent). An LLM judge (another model,
  rubric of concrete claims, candidate treated as untrusted data) is an optional live extra that never
  gates.
- **The gate**: pass rate >= the dataset's threshold (0.85-0.90), every `critical` case (injection,
  personal data) passing, no harness error. A null baseline (every answer emptied) must fail, or the
  graders are not grading.
- The suite is a JUnit class tagged `ai-eval`, excluded from the default build; the graders and the
  product guardrails have ordinary unit tests in it.

### 2. Kill switches - `tms.ai.features.<code>.enabled`

- One boolean per metering code (`AiFeatures.ALL`), **default true**: an installation that sets nothing
  behaves as before. Configuration only (`AiFeatureSwitches`, bound from `tms.ai.features.*`; the
  environment form is `TMS_AI_FEATURES_<CODE>_ENABLED`, code without separators) - a deployment
  decision taken by its operator, not a company setting and not a table.
- Checked in `AiAssistant.availability(scope, feature)` after the installation switch and **before** the
  company switch, and again in `complete` / `converse`: a switched-off feature answers
  `FEATURE_DISABLED` (`AiAvailability`, `AiNarrationStatus`) before any model call, with nothing metered;
  the route assistant answers `503 feature-not-configured` naming the property. Every feature still
  returns its deterministic part.
- «Centro de IA» shows it read-only: the capability reads `FEATURE_DISABLED` with the property in its
  detail, and `featureSwitches` lists every feature's switch. A key that names no feature is logged at
  startup, so a typo is not a silent no-op.

### 3. Output guardrails hardened

- **Never trust a structured answer's prose.** `AiTextGuard.clean` removes links, images, HTML and
  control characters from every piece of model text a screen shows (Ask's answer, briefing,
  explanation, driver account, intake warnings, mapping reasons and notes, document notes, address
  parts, route rationale). TMS links are built by code.
- **No invented numbers.** `GroundedNumbers` checks every figure and code of the briefing and of the
  discrepancy explanation against the facts sent; one that is not there drops the narration (status
  `FAILED`, deterministic part shown). Prompts were bumped (`copilot-briefing-v3`,
  `settlement-discrepancy-v2`) so no cached prose of the old prompt is served.
- **Rules over the model where it matters.** The explainer may not leave APPROVE on a discrepancy the
  baseline rejects (duplicate, currency mismatch): it becomes INVESTIGATE, LOW. The address normaliser
  drops a street number the input never wrote and keeps the input's country.
- **Data-not-instructions** is now stated in the explainer's and the briefing's prompts too (the
  carrier's line description and penalty reason are third-party text).
- **Less personal data sent.** The driver's dictated phones, e-mails and id numbers are replaced before
  sending and scrubbed from the answer; the senders of a pasted order become `[contacto N]` (stable per
  sender); the smart importer masks data-like column labels and, when the first row is data (a file
  without headers), every label, mapping the model's answer back to the real column.
- **Time.** A «Pregúntale al TMS» question is bounded in wall-clock as well (`tms.ai.ask.max-duration`,
  default 120 s): past it no further turn starts and the answer is `TRUNCATED` with the tools already
  read.

### 4. The eval gate before a customer

A feature is enabled for a customer - their company switch, or a kill switch turned back on after an
incident - only after a **live** run of that feature's dataset clears its gate on the model and settings
that customer will use, and the report (`docs/ai/evals/live/`) is kept with the release. A change to a
feature's prompt, schema or model re-opens the gate. The mock run is part of every change to an AI
feature, like any other test.

### Consequences

- `AiAvailability` and `AiNarrationStatus` gain `FEATURE_DISABLED`; the frontend shows it (Centro de IA,
  the assistant panel) and every other screen falls back to its generic "IA no disponible" text.
- `AiHubView` gains `featureSwitches`; `AiAssistant`'s constructor takes the switches
  (`AiFeatureSwitches.allOn()` in tests that are not about them).
- A narration that invents a figure now costs its tokens and shows the deterministic part - the right
  trade: the eval reports how often it happens, and the prompt says it plainly.
- Known limits: the "no invented numbers" check is lexical (a figure equal to a fact by coincidence
  passes); Ask's answers are graded for it in the evals but not dropped in the product, because they
  legitimately compute totals and differences; header masking cannot recognise a lone personal name
  used as a column label when the rest of the row looks like headers.
