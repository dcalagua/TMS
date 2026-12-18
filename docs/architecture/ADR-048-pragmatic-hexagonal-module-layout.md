# ADR-048 - Pragmatic hexagonal module layout (J-01, J-02)

**Status:** Accepted (company backend guidelines J-01 and J-02, "hexagonal pragmática").
**Date:** 2026-12-16
**Amends:** ADR-001 (it fixed React -> Spring Boot -> PostgreSQL; it said nothing about the inside of a module).
**Scope of this change:** `ai`, `intelligence`, `routing`, (2026-12-17) `tracking`, `appointments`, `audit`,
`costing`, `rates`, `fleet`, `masterdata`, `notification`, `orders`, `settlement` and `planning`, and (2026-12-18)
`iam` and `integration` are brought to the layout and held to it by ArchUnit - every module of the code base; the
domain rules are enforced on every module. No schema, endpoint, permission or behaviour changes.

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

On `ai`, `appointments`, `audit`, `costing`, `fleet`, `iam`, `integration`, `intelligence`, `masterdata`,
`notification`, `orders`, `planning`, `rates`, `routing`, `settlement` and `tracking` (`HEXAGONAL_MODULES`):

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

### 5. `tracking` (2026-12-17)

| Class | From | To |
|---|---|---|
| `TrackingProviderPort` | `domain` | `application.port` (pull a vehicle's last position, ADR-007) |
| `GpsProviderClient` | `domain` | `application.port` (a polled GPS vendor, ADR-007 addendum; `Account`, `Device`, `Fix` travel with it) |
| - | - | `application.port.TrackingPositionStorePort` (new): `saveAll`, `findInstantsBetween`, `findWatermarks`, `findLatestForTrip` |
| - | - | `application.port.GpsConnectionStorePort` (new): the connection queries, `saveAndFlush`, `delete` |
| - | - | `application.port.GpsDeviceMappingStorePort` (new): the mapping queries, `discover`, `saveAll`, `deleteAll`, `flush` |
| - | - | `application.port.GpsPollClaimsPort` (new): `claimDue`, `complete`; `Claim` and `Verdict` move here from `GpsPollClaims` |
| - | - | `application.port.GpsEndpointPolicyPort` (new): `require` - the SSRF guard resolves host names, so it stays infrastructure |
| - | - | `infrastructure.TrackingPositionStoreAdapter`, `GpsConnectionStoreAdapter`, `GpsDeviceMappingStoreAdapter` (new): pass-throughs to the JPA repositories |
| `GpsPollClaims`, `GpsEndpointPolicy` | `infrastructure` | unchanged, now implement their ports |
| `security.GpsWebhookAuthentication`, `GpsWebhookAuthenticationFilter`, `GpsWebhookSecurityConfig` | `security` | `api.security`: the signed webhook's own chain is the inbound HTTP edge and depends on `application` only |

Spring Data's vocabulary stays behind the ports: `findLatestForTrip` takes an `int` (the adapter builds the
`Limit`), and the watermark projection becomes the port's `FeedWatermark` record. `DisabledTrackingProvider`,
`GeotabGpsClient` and `WialonGpsClient` were already in `infrastructure`. Six application services
(`GpsConnectionService`, `GpsPollingService`, `GpsPositionRelay`, `GpsWebhookService`,
`TrackingIngestionService`, `TrackingQueryService`) now receive only ports. A scan of every `domain` package
found no other port and no Spring Data to move.

### 6. `appointments`, `audit`, `costing` and `rates` (2026-12-17)

Their application services called their own Spring Data repositories. Each repository the application uses
now sits behind a store port in `application.port`, implemented by a `@Component` adapter in
`infrastructure`; the repositories stay where they were and the other infrastructure classes
(`OwnFleetProposalCostingAdapter`, `TripCostLookupAdapter`, `TripCostAnalyticsAdapter`) keep calling them
directly.

| Module | Port (new) | Adapter (new) | Used by |
|---|---|---|---|
| `appointments` | `AppointmentStorePort`, `LocationResourceStorePort`, `ResourceCalendarStorePort`, `ResourceBlockedSlotStorePort` | `...StoreAdapter` each | `AppointmentService`, `LocationResourceService` |
| `audit` | `AuditEventStorePort` (`save`, `findPage`) | `AuditEventStoreAdapter` | `AuditEventRecorder`, `AuditQueryService` |
| `costing` | `OwnFleetCostProfileStorePort` | `OwnFleetCostProfileStoreAdapter` | `OwnFleetCostingService`, `OwnFleetCostProfileService` |
| `rates` | `RateCardStorePort` (with `findPage`), `TripCostStorePort` | `RateCardStoreAdapter`, `TripCostStoreAdapter` | `RateCardService`, `CarrierQuotationService`, `TripCostService` |

The ports keep the repository's method names (the query each call runs stays obvious) and expose only the
methods the services use. Paged lists no longer pass Spring Data's `Specification`, `Pageable` or `Sort`
through the application: `findPage(companyId, filter, order, page, size)` takes the order as
`PageQuery.SortTerm`s and answers a `PageResponse` of entities; the adapter builds the specification
(`AuditEventSpecifications`, `RateCardSpecifications`, unchanged) and the `PageRequest`. The order stays the
service's decision - the sortable properties, the default (`occurredAt` desc, `code` asc) and the audit
trail's `id` tie-breaker - and `AuditEventStoreAdapterTest` / `RateCardStoreAdapterTest` check the
translation. The company remains a separate argument of every finder, never a filter field.

### 7. `fleet`, `masterdata` and `notification` (2026-12-17)

The same treatment, on 36 application services. Every Spring Data repository the application uses sits behind a
store port with the repository's method names, implemented by a pass-through `@Component` adapter; the
infrastructure classes that implement `shared.reference` lookups keep calling the repositories directly.

| Module | Ports (new, `application.port`) | Notes |
|---|---|---|
| `fleet` | `CarrierStorePort`, `DriverStorePort`, `DriverShiftStorePort`, `FleetComplianceSettingsStorePort`, `FleetDocumentPolicyStorePort`, `FleetDocumentStorePort`, `ResourceUnavailabilityStorePort`, `VehicleStorePort`, `VehicleTypeStorePort`, `WorkAssignmentStorePort` | `findPage` on carriers, drivers (with `today`), fleet documents (with `today`, `alertDays`), vehicles and vehicle types |
| `masterdata` | `FrequencyStorePort`, `FrequencyExceptionStorePort`, `LocationStorePort`, `LocationFrequencyStorePort`, `MaterialProfileStorePort`, `RouteStorePort`, `RouteStopStorePort`, `ZoneStorePort` | `findPage` on frequencies, locations, material profiles, routes and zones; the geocoding finders take an `int limit` (the adapter builds the `PageRequest`); `RouteStopStorePort.countByRouteIds` answers a `Map` instead of Spring Data's `RouteStopCount` projection |
| `notification` | `NotificationStorePort`, `CustomerNotificationStorePort`, `CustomerNotificationPolicyStorePort`, `OrderNotificationContactStorePort`; `CustomerNotificationOutboxPort`, `DriverPushOutboxPort`, `PushDeviceStorePort` (the JDBC outboxes and device store implement them; their records - `EnabledPolicy`, `NewMessage`, `Claimed`, `NewPush`, `QueuedPush`, `Target`, `DeviceRow` - move into the ports) | `CustomerMessagingPort` and `PushNotificationPort` move from `application` to `application.port`. The customer-message list's JPA `Specification` moves from `CustomerNotificationService` into the adapter, which receives a `Criteria` record whose day bounds the service has already turned into instants in the company's zone; `countByStatusSince` answers a `Map` instead of `Object[]` rows; the bell feed takes an `int limit` |

`shared.persistence.SpringDataPages` holds the translation (`PageRequest`, `Sort`, `PageResponse`) for every
store adapter, `audit` and `rates` included. The import services keep using `shared.imports.infrastructure.
ImportBatchRepository`, which is shared code and outside the module rules.

### 8. `orders`, `settlement` and `planning` (2026-12-17)

The same treatment on the three largest modules (80, 75 and 271 classes under `application`). Two kinds of port:

- **Store ports** over the Spring Data repositories, named `<Entity>StorePort`, with pass-through
  `<Entity>StoreAdapter`s - orders 9, settlement 14, planning 18.
- **Ports extracted from the JDBC classes** (`*Queries`, `*Store`, `CostAllocationRepository`), named after the class
  plus `Port` (`CostAllocationStorePort` for the last one): the class implements the port, and the nested records
  and enums the application reads, plus the constants it shares (`CarrierScorecardQueriesPort.OWN_FLEET`,
  `CollectionTaskStorePort.UNFINISHED_TRIP`), move into it - orders 5, settlement 5, planning 17. A class
  inherits its interface's member types, so the other infrastructure classes that write `CodCollectionStore.TripRow`
  keep compiling unchanged.

How Spring Data's vocabulary left the application:

| Was in the application | Is now |
|---|---|
| `Specification`s built in services (`OrderSchedulingService`'s board, `OrderPlanningService`'s planning candidates, `OrderStatusCountService`, `FreightClaimService`, `IncidentCentreService`, `AccrualService`) | Records in the port - `TransportOrderStorePort.BoardCriteria`, `FreightClaimStorePort.Criteria`, `FreightAccrualStorePort.Criteria` - or the application's own filter (`OrderFilter`, `PlannableOrderQuery`, `TripFilter`, `PlanningRunFilter`); the adapter builds the specification (`TransportOrderSpecifications`, `OrderSchedulingSpecifications`, `TripSpecifications`, `PlanningRunSpecifications`, unchanged). The claim-number `LIKE` escaping moved with it. |
| `findAll(spec, PageRequest)` / `Page<E>` | `findPage(..., List<SortTerm> order, page, size)` answering `PageResponse<E>`; a capped read without a count is `findFirst(..., order, limit)` |
| Four paged invoice finders chosen in `SettlementService.list` | `CarrierInvoiceStorePort.findPage(companyId, carrierId, statuses, ...)`; the adapter picks the finder |
| `findPublishable(..., Pageable)` pairs (with and without `updatedSince`) | One port method with a nullable `updatedSince`; the adapter keeps the two queries (PostgreSQL cannot type a null bind used only in `IS NULL`) |
| `PageRequest.of(0, n)` as a limit (control tower panels, emission source, widget candidates, portal invoices, pending payment requests, recent surveys) | `int limit`; the adapter builds the `PageRequest` |
| Spring Data projections nested in the repositories (`OrderStatusCount`, `OrderLineCount`, `ActiveBlockingHold`, `TripLoad`, `TripLoadRow`, `TripCount`, `TripStatusRow`, `TripStatusCount`, `TripDailyStatusCount`, `TripUtilizationTotals`, `SequenceSavingRow`, `RunOrderCount`, `TripStopCount`, `StopServiceTotals`, `TripExceptionCount`, `ExceptionDailyCount`, `DeliveryDailyCount`, `TenderStatusCount`) | Declared in the store port; the repository returns the port's interface (Spring Data maps an interface projection wherever it is declared) |
| `Object[]` rows (`DeliverySurveyRepository.countByRating`, `CarrierInvoiceRepository.sumApprovedLinesForTrip`) | A `Map<Integer, Long>` and the port's `ApprovedTripSum` record |
| `FreightAccrualRepository.tripLockName(...)` passed to `lockTripForAccrual` | `FreightAccrualStorePort.lockTripForAccrual(companyId, tripId)`; the advisory-lock key stays in infrastructure |
| `TransportOrderStatusCounts` (Criteria API over a `Specification`) | Called by `TransportOrderStoreAdapter.countByStatus(companyId, OrderFilter)` |

Also in `settlement`:

- `FiscalDocumentValidationPort` and `PayableExportPort` move from `application` to `application.port`; their
  implementations `DisabledFiscalDocumentValidationAdapter`, `JsonPayableExportAdapter` and
  `CsvPayableExportAdapter` move to `infrastructure` (with `CsvPayableExportAdapterTest`; the disabled validator's
  test becomes `DisabledFiscalDocumentValidationAdapterTest`).
- `CostToServeController` and `EmissionController` no longer import `infrastructure`: the grouping is
  `CostToServeQueriesPort.GroupBy`, a plain enum (`CUSTOMER`, `DESTINATION`, `ROUTE`). The SQL expressions it used
  to carry are now a `switch` inside `CostToServeQueries` - still fixed text, never the caller's.

`planning`'s own interfaces stay where they are: `PlanningEngine` (every engine is an application class) and
`application.optimization.RouteSequenceOptimizer` (implemented by `JspritRouteSequenceOptimizer` in
`infrastructure` and decorated by `PartitionedRouteSequenceOptimizer` in `application`, so it is not a port in
rule 5's sense). `DocumentEvidenceStore` was already an application class.

### 9. `iam` and `integration` (2026-12-18)

The last two modules. Both had packages beside the four layers (J-01) and application services that imported
their own infrastructure (J-02): ten in `iam`, thirteen in `integration`.

**Packages.** A sub-feature now lives under each layer, as `planning.application.optimization` does; nothing else
in the classes changed.

| Was | Is |
|---|---|
| `iam.entitlements.<layer>`, `iam.inventory.<layer>`, `iam.lifecycle.<layer>`, `iam.provisioning.<layer>` | `iam.<layer>.entitlements`, `.inventory`, `.lifecycle`, `.provisioning` |
| `iam.provisioning.security` | `iam.api.security` (three classes elsewhere, see the security table) |
| `integration.connector.<layer>` | `integration.<layer>.connector` |
| `integration.security`, `integration.connector.security` | `integration.api.security` (one class elsewhere) |

Interfaces the application already owned moved into `application.port` with their names: `iam`'s
`AuthLinkIssuer` (was `application`), `EntitlementStore`, `TenantInventoryStore` and `LifecycleStore` (were their
features' `application`), and `IdentityRepository`, which sat in `infrastructure` and is now
`IdentityStorePort` (`JdbcIdentityRepository` implements it); `integration`'s `WebhookSender` (was `application`)
and `OdooGateway`, `SapB1Gateway`, `TiendanubeGateway` (were `connector.application`).

**Ports created in `iam.application.port`.** `iam` has no Spring Data: its stores are plain JDBC classes (the
reason is in `CompanyAdministrationRepository`'s javadoc), so they implement the port themselves, as section 8's
`*Queries` classes do, and the nested records the application reads move into the port.

| Port | Implemented by | Used by |
|---|---|---|
| `UserAdministrationStorePort` (`RoleReference`, `ExistingAppUser`, `ExistingMembership`) | `UserAdministrationRepository` | `UserAdministrationService`, `UserInvitationService`, `PasswordResetService` |
| `CompanyAdministrationStorePort` | `CompanyAdministrationRepository` | `CompanyAdministrationService`, `UserAdministrationService` |
| `PlatformProvisioningStorePort` (`ExistingProfile`, `NewProvisioning`) | `PlatformProvisioningRepository` | `PlatformProvisioningService`, `PlatformTenantProvisioner` |
| `CashOnDeliverySettingsStorePort`, `DriverAppSettingsStorePort`, `OrderRedeliverySettingsStorePort` | `JdbcCashOnDeliverySettingsAdapter`, `JdbcDriverAppSettingsAdapter`, `JdbcOrderRedeliverySettingsAdapter` | the three settings services |

The three settings ports **extend** the shared read port (`shared.settings.CashOnDeliverySettingsPort`,
`DriverAppSettingsPort`, `OrderRedeliverySettingsPort`) and add the writes only `iam` makes, so one bean still
answers every other module's question and the settings screen. `JdbcTenantInventoryRepository` keeps calling
`PlatformProvisioningRepository` directly (infrastructure to infrastructure, as in section 6).

**Ports created in `integration.application.port`.**

| Port | Implemented by | Used by |
|---|---|---|
| `IntegrationClientStorePort` | `IntegrationClientStoreAdapter` | `IntegrationAuthenticationService`, `IntegrationClientService`, `OrderConnectorRuntime` |
| `IntegrationRequestStorePort` (projection `RequestStatusCount`) | `IntegrationRequestStoreAdapter` | `IntegrationInboxService`, `IntegrationClientService`, `IntegrationHealthService` |
| `WarehouseOrderEventStorePort` | `WarehouseOrderEventStoreAdapter` | `WarehouseOrderEventRecorder` |
| `WebhookDeliveryStorePort` (projection `DeliveryStatusCount`) | `WebhookDeliveryStoreAdapter` | `WebhookDeliveryQueue`, `WebhookSubscriptionService`, `IntegrationHealthService` |
| `WebhookDeliveryAttemptStorePort` | `WebhookDeliveryAttemptStoreAdapter` | `WebhookDeliveryQueue`, `WebhookSubscriptionService` |
| `WebhookSubscriptionStorePort` | `WebhookSubscriptionStoreAdapter` | `WebhookSubscriptionService` |
| `OrderConnectorStorePort` | `connector.OrderConnectorStoreAdapter` | `OrderConnectorService`, `OrderConnectorIntakeService`, `OrderConnectorRuntime`, `OdooPollService`, `SapB1PollService` |
| `OrderConnectorEventStorePort` | `connector.OrderConnectorEventStoreAdapter` | `OrderConnectorService`, `OrderConnectorIntakeService`, `OdooPollService`, `SapB1PollService` |
| `OrderConnectorDirectoryPort` (`ResolvedConnector`, `DuePoll`) | `connector.OrderConnectorDirectory` (JDBC on the owning connection, unchanged) | `CommerceWebhookService`, `OdooPollService`, `SapB1PollService` |

Spring Data's vocabulary left the application as in sections 6-8. The paged lists - clients, subscriptions, a
subscription's deliveries, a client's request history, a connector's events - are `findPage(..., List<SortTerm>
order, page, size)` answering `PageResponse`; the sortable properties and the defaults (`name` ascending,
`receivedAt` and `createdAt` descending) stay in the services, and `WebhookDeliveryStoreAdapter.findPage` picks
among the repository's four finders by the filters present, as settlement's invoice adapter does. `claimDue` and
the two write-back finders of the connectors take an `int limit`. The two projections are declared in the ports and
returned by the repositories.

**Security classes.** Each class went where its dependencies allow it:

| Class | Was | Is | Why |
|---|---|---|---|
| `PlatformProvisioningSecurityConfig`, `PlatformM2mJwtDecoders`, `PlatformProvisioningAuthentication`, `PlatformInventoryAccess`, `PlatformProvisioningProperties` | `iam.provisioning.security` | `iam.api.security` | The MasterAdmin chain is the inbound HTTP edge; only `api` uses them |
| `PlatformCaller` | `iam.provisioning.security` | `iam.application.provisioning` | A record of four strings that every MasterAdmin use case receives, with no Spring Security. The claim bounding it did (`bounded`, `MAX_CLAIM_LENGTH`) moved into `PlatformProvisioningAuthentication`, which reads the claims and builds it |
| `PlatformScopes` | `iam.provisioning.security` | `iam.application.provisioning`, constants only | `PlatformInventoryProperties` (application) refuses the reserved scopes and the chain grants them: both read the same constants. Reading the scopes out of a `Jwt` is Spring Security and became `PlatformProvisioningAuthentication.scopesOf` |
| `PlatformInventoryProperties` | `iam.provisioning.security` | `iam.application.inventory` | `@ConfigurationProperties` without Spring Security; `PlatformTenantInventoryService` reads it |
| `IntegrationSecurityConfig`, `IntegrationAuthenticationFilter` | `integration.security` | `integration.api.security` | Inbound HTTP edge |
| `OrderConnectorWebhookSecurityConfig` | `integration.connector.security` | `integration.api.security` | Inbound HTTP edge |
| `IntegrationAuthenticationToken` | `integration.security` | `integration.application` | See the first deviation |

**Deviations.**

1. **`IntegrationAuthenticationToken` is a Spring Security type in `application`, not behind a port.** The filter
   (`api.security`) creates it, `api.IntegrationPrincipalArgumentResolver` reads it and
   `connector.OrderConnectorRuntime` (`application`) installs one to act as the connector's credential. Rule 3
   leaves `application` (or `domain`) as the only layer both `api` and `application` may use, and `domain` may not
   carry Spring Security (rule 6), so a port would not remove the type from `application`; it would only add an
   interface in front of it. `orders.application.PublicTrackingAuthentication` is the precedent, and other
   application classes already import Spring Security.
2. **One port method is not the repository's name.** The dispatcher re-reads a delivery it has already claimed by
   its bare id - Spring Data's `findById`, which `TenantScopedRepositoryTest` allowed only in
   `WebhookDeliveryQueue`. The port names it `findClaimedById`; the adapter, which now makes the `findById` call,
   takes the queue's place in `DELIBERATE_UNSCOPED_READS`, and a new rule,
   `only_the_webhook_dispatcher_reads_a_claimed_delivery`, refuses a `findClaimedById` call from any class but
   `WebhookDeliveryQueue`, so the original guarantee holds.

**Tests.** Tests that were already split by layer followed their classes (`iam.api.provisioning`,
`iam.application.provisioning`, `iam.infrastructure.provisioning`, `iam.api.security`,
`integration.application.connector`). The flat feature packages `iam.entitlements`, `iam.inventory`,
`iam.lifecycle` and `integration.connector` stay as they are: they hold fixtures and cross-layer tests (web slice,
service and an in-memory store together), and no rule applies to test packages. Tests that mocked an
infrastructure class now mock the port, and `InMemoryPlatformProvisioningRepository` implements
`PlatformProvisioningStorePort` instead of extending the JDBC class.

## Consequences

- J-01 and J-02 hold for `ai`, `appointments`, `audit`, `costing`, `fleet`, `iam`, `integration`,
  `intelligence`, `masterdata`, `notification`, `orders`, `planning`, `rates`, `routing`, `settlement` and
  `tracking` - all sixteen modules - and cannot regress silently; the domain rules hold for the whole code base.
- A module joins `HEXAGONAL_MODULES` the day it is brought to the skeleton. A master-data CRUD may stay as
  controller -> service -> Spring Data repository (guideline exception) and is then not listed.
- Renames visible to readers of older ADRs: `RoutingProviderAdapter` is `RoutingProviderPort` (ADR-010, ADR-045);
  `AnthropicStopSequenceAdvisor` is `StopSequenceAdvisorService` + `AnthropicStopSequenceModel` (ADR-030);
  `tracking.domain.TrackingProviderPort` and `tracking.domain.GpsProviderClient` are in
  `tracking.application.port` (ADR-007); `tracking.security` is `tracking.api.security`;
  `notification.application.CustomerMessagingPort` and `PushNotificationPort` are in
  `notification.application.port` (ADR-032, ADR-039); `settlement.application.FiscalDocumentValidationPort` and
  `PayableExportPort` are in `settlement.application.port`, their adapters in `settlement.infrastructure`
  (ADR-023, ADR-027); `CostToServeQueries.GroupBy` is `CostToServeQueriesPort.GroupBy` (ADR-026).
  Migration V38 mentions the old name in a comment and is not edited (applied migrations are immutable).
- Renames of section 9: `iam.provisioning`, `iam.entitlements`, `iam.lifecycle` and `iam.inventory` are
  `iam.<layer>.<feature>` (ADR-012, ADR-017, ADR-021, updated); `iam.provisioning.security` is
  `iam.api.security`, except `PlatformCaller` and `PlatformScopes` (`iam.application.provisioning`) and
  `PlatformInventoryProperties` (`iam.application.inventory`); `PlatformScopes.of(Jwt)` is
  `PlatformProvisioningAuthentication.scopesOf`; `iam.infrastructure.IdentityRepository` is
  `iam.application.port.IdentityStorePort`; `integration.connector` is `integration.<layer>.connector` (ADR-038,
  updated in CLAUDE.md); `integration.security` and `integration.connector.security` are
  `integration.api.security`, except `IntegrationAuthenticationToken` (`integration.application`). Dated reviews
  and logs (`docs/security/REVIEW_2026-11-30_NEW_SURFACES.md`, `docs/roadmap/2026-10-enterprise/OVERNIGHT_LOG.md`,
  `docs/superpowers/evidence/`) keep the paths of their date.

## Debt (not changed here)

- **`shared.api` exceptions in domain.** `settlement.domain` (`CarrierInvoice`, `CarrierPaymentRequest`,
  `FreightClaim`) and `fleet.domain.WorkAssignment` throw `ConflictException` / `InvalidRequestException`.
  They are plain `RuntimeException`s, but they live in a package called `api`; moving them to a neutral
  `shared` package would empty rule 7's allow-list.
- **Hibernate and Jackson annotations in domain.** 89 entities use `@UuidGenerator`, 71 `@CreationTimestamp`,
  55 `@UpdateTimestamp` (plus `@JdbcTypeCode`, `@Immutable`, `@DynamicUpdate`, `@ColumnTransformer`), and 6
  domain classes use Jackson. They are mapping annotations, not Spring; the guideline names
  `jakarta.persistence` only, so whether Hibernate's own mapping annotations are acceptable is for the
  architecture owner to confirm. Rule 6 does not forbid them.
