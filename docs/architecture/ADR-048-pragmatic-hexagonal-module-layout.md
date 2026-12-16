# ADR-048 - Pragmatic hexagonal module layout (J-01, J-02)

**Status:** Accepted (company backend guidelines J-01 and J-02, "hexagonal pragmática").
**Date:** 2026-12-16
**Amends:** ADR-001 (it fixed React -> Spring Boot -> PostgreSQL; it said nothing about the inside of a module).
**Scope of this change:** `ai`, `intelligence` and `routing` are brought to the layout and held to it by
ArchUnit; the domain rules are enforced on every module. No schema, endpoint, permission or behaviour changes.

## Context

The company guidelines for Java backends decide a *pragmatic* hexagonal architecture:

- **J-01 (mandatory).** Four layers per module: `api`, `application` (with `application/port`), `domain`,
  `infrastructure`. What is cross-cutting goes in `shared`, kept small and free of business logic.
- **J-02 (mandatory).** The application depends on ports, not on infrastructure: an application service
  receives interfaces from `application/port`; their implementations live in `infrastructure`.
- **Domain.** `jakarta.persistence` is allowed on domain entities - mapping annotations and nothing else.
  Spring, Spring Data (auditing, `Persistable`), Lombok and any `api` or `infrastructure` class are not.
- **New domains with complex rules** (rates, stock allocation, settlement) are modelled pure, with a mapper in
  `infrastructure`. **A master-data CRUD needs no ports of its own** - controller, service and repository -
  but keeps the same folder skeleton.

Three modules did not follow the skeleton:

| Module | Before |
|---|---|
| `routing` | No `api`. `RoutingService` imported `infrastructure.TravelEstimateRepository` and `TravelEstimateBulkStore`; `RoutingConfig` (in `application`) imported `infrastructure.OsrmRoutingProperties`; the provider interface `RoutingProviderAdapter` sat in `domain`; the local estimator, an implementation of it, sat in `application`. |
| `ai` | Only `infrastructure`: one class held the prompt, the answer schema, the rules and the SDK call, and implemented `StopSequenceAdvisorPort` directly. |
| `intelligence` | `api`, `application`, `infrastructure`; no `domain`, no `application/port`. Its outbound interfaces were spread over `application`, `application.delayrisk` and `application.hub`. |

A scan of every `..domain..` package found **no Spring and no Spring Data** (nothing to move) and no Lombok
(the build has no Lombok dependency).

## Decision

### 1. `routing`

| Class | From | To |
|---|---|---|
| `RoutingProviderAdapter` | `domain` | `application.port.RoutingProviderPort` (renamed: an interface the application needs is a port) |
| - | - | `application.port.FallbackRoutingProviderPort` (new): the provider of last resort, adds `estimateAt` |
| - | - | `application.port.TravelEstimateCachePort` (new): leg-by-leg cache - `findLeg`, `saveAndFlush`, `deleteExpired` |
| - | - | `application.port.TravelEstimateBulkCachePort` (new): matrix cache - `findFresh`, `upsert` |
| `LocalGeodesicRoutingProvider` | `application` | `infrastructure`, implements `FallbackRoutingProviderPort` |
| `RoutingConfig` | `application` | `infrastructure` |
| - | - | `infrastructure.TravelEstimateCacheAdapter` (new): pass-through to the JPA repository |
| `TravelEstimateBulkStore` | `infrastructure` | unchanged, now implements `TravelEstimateBulkCachePort` |
| - | - | `api/package-info.java`: the module has no HTTP API; it is reached through `shared.reference.RoutingPort` |

`TravelEstimateRow` stays in `domain`: a JPA entity with mapping annotations, which the guideline allows. The
adapters are pass-throughs on purpose - query, flush, exception translation and transactions are unchanged.

### 2. `ai`

| Class | Layer | Role |
|---|---|---|
| `StopSequencePrompt` | `domain` | The fixed instructions and the geometry-only question (was inside the Anthropic class) |
| `StopSequenceAdvisorService` | `application` | Provider of `StopSequenceAdvisorPort`, bean `PROVIDER_BEAN` (as before): checks availability, asks the model, logs |
| `StopSequenceModelPort` | `application.port` | `configured()`, `propose(systemPrompt, userMessage)` |
| `AnthropicStopSequenceModel` | `infrastructure` | Was `AnthropicStopSequenceAdvisor`: only the SDK call, the answer schema and error translation |
| `api/package-info.java` | `api` | No HTTP API: masterdata's «Optimizar paradas» asks through the shared port |

The Anthropic SDK is now confined to `ai.infrastructure` and `intelligence.infrastructure`
(`ModuleBoundaryTest.anthropic_sdk_stays_inside_the_ai_module`, tightened).

### 3. `intelligence`

- **`application.port`**: `AiAssistPort`, `AiCompanySwitch`, `AiUsageLedger`, `DelayRiskModelStore`,
  `AiHubSettingsStore`, `AiUsageStatistics` - every interface implemented in `infrastructure`.
- **`domain`**: the vocabulary of an assisted exchange and its guardrails - `AiRequest`, `AiResult`, `AiTurn`,
  `AiMessage`, `AiContent`, `AiToolCall`, `AiToolDefinition`, `AiToolResult`, `AiOutcome`, `AiEffort`,
  `AiNarrationStatus`, `AiAvailability`, `AiFeatures`, `AiTextGuard`, `GroundedNumbers`, `ContextHash`.
- **`domain.delayrisk`**: the model - `DelayRiskModel`, `DelayRiskCalibration`, `DelayRiskFeature`, `RiskBand`,
  `RiskProvenance`.
- **`domain.copilot`**: `Finding`, `FindingCode`, `FindingItem`, `FindingSeverity`.

The criterion for `domain`: no Spring, no dependency on another module, and nothing it references left behind
in `application`. `DelayRiskPredictor`, `DelayRiskFitter` and `StopFeatures` read
`planning.application.StopPunctualityService.PunctualityStop`, so they stay application services; so do the
pure helpers of `documents`, `smartimport` and `hub`, which may move later class by class - the rules below
keep any move honest. `intelligence` stays outside `ModuleBoundaryTest.BUSINESS_MODULES` (ADR-035: it reads
other modules' application layer).

### 4. Rules (`architecture/HexagonalLayersTest`)

On `ai`, `intelligence` and `routing` (`HEXAGONAL_MODULES`):

1. Every class lives in `api`, `application`, `domain` or `infrastructure` (the module root keeps only its
   `package-info`).
2. The four layers and `application/port` exist in source in every module.
3. Inside a module, `domain` depends on nothing but itself; `application` on `domain`; `api` and
   `infrastructure` on both; nothing depends on `api` or `infrastructure`.
4. Top-level types of `application.port` are interfaces.
5. Every implementation of an `application.port` interface lives in `infrastructure`.

On **every** module:

6. `..domain..` does not depend on `org.springframework..` (Spring Data included) or `lombok..`.
7. `..domain..` does not depend on any `..api..` or `..infrastructure..` class, except
   `shared.api.ConflictException` and `shared.api.InvalidRequestException` (see Debt).

## Consequences

- J-01 and J-02 hold for `ai`, `intelligence` and `routing` and cannot regress silently; the domain rules hold
  for the whole code base.
- A module joins `HEXAGONAL_MODULES` the day it is brought to the skeleton. A master-data CRUD may stay as
  controller -> service -> Spring Data repository (guideline exception) and is then not listed.
- Renames visible to readers of older ADRs: `RoutingProviderAdapter` is `RoutingProviderPort` (ADR-010, ADR-045);
  `AnthropicStopSequenceAdvisor` is `StopSequenceAdvisorService` + `AnthropicStopSequenceModel` (ADR-030).
  Migration V38 mentions the old name in a comment and is not edited (applied migrations are immutable).

## Debt (not changed here)

- **J-02 elsewhere.** Application services import their own module's infrastructure (mostly Spring Data
  repositories) in appointments (2 files), audit (2), costing (2), fleet (12), iam (8), integration (7),
  masterdata (13), notification (11), orders (21), planning (65), rates (3), settlement (16) and tracking (6).
  None of them has `application/port`. The master-data CRUDs among them fall under the guideline's exception;
  the rest (planning, settlement, orders above all) need ports module by module.
- **J-01 elsewhere.** `iam` (`entitlements`, `inventory`, `lifecycle`, `provisioning`), `integration`
  (`connector`, `security`) and `tracking` (`security`) have packages beside the four layers.
- **`shared.api` exceptions in domain.** `settlement.domain` (`CarrierInvoice`, `CarrierPaymentRequest`,
  `FreightClaim`) and `fleet.domain.WorkAssignment` throw `ConflictException` / `InvalidRequestException`.
  They are plain `RuntimeException`s, but they live in a package called `api`; moving them to a neutral
  `shared` package would empty rule 7's allow-list.
- **Hibernate and Jackson annotations in domain.** 89 entities use `@UuidGenerator`, 71 `@CreationTimestamp`,
  55 `@UpdateTimestamp` (plus `@JdbcTypeCode`, `@Immutable`, `@DynamicUpdate`, `@ColumnTransformer`), and 6
  domain classes use Jackson. They are mapping annotations, not Spring; the guideline names
  `jakarta.persistence` only, so whether Hibernate's own mapping annotations are acceptable is for the
  architecture owner to confirm. Rule 6 does not forbid them.
