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
  is exactly the surface through which it could.
- **A global budget.** The largest tenant would spend everyone's quota, invisibly to the others.
- **Storing prompts or answers for audit.** A second copy of tenant data with none of the source's
  rules; the ledger records that a call happened and what it cost, which is what metering needs.

## Relation to ADR-030 (added at integration, 2026-11-30)

This ADR was written in parallel with ADR-030 (AI assistants and route stop sequencing, `com.ebim.tms.ai`)
and was renumbered from 030 to 035 when both met. They coexist:

- **One key.** Both read `tms.ai.anthropic.api-key`, bound to `ANTHROPIC_API_KEY` (the older
  `TMS_AI_ANTHROPIC_API_KEY` is still accepted as a fallback in `application.yml`).
- **Two switches here, none there.** ADR-030's route assistant is on whenever the key is set; the
  copilot and explainer of this ADR additionally need `tms.ai.enabled` and the company's
  `company_settings.ai_enabled`.
- **SDK boundary.** `ModuleBoundaryTest.anthropic_sdk_stays_inside_the_ai_module` admits both
  `com.ebim.tms.ai` and `com.ebim.tms.intelligence.infrastructure`.
- **Follow-up.** ADR-030's `StopSequenceAdvisorPort` adapter should move onto `AiAssistPort` so that its
  calls are metered in `tms.ai_usage` and count against the daily budget. Not done tonight.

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
