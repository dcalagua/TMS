# Frontend API types generated from the OpenAPI contract

> **Status (2026-12-21): complete.** EBIM guideline **F-02** ("types are generated, never written by hand"), decided
> in [ADR-049](../architecture/ADR-049-frontend-types-generated-from-openapi.md) and its addendum. Done: the contract
> corrected in the backend, versioned, the generation, both CI checks and **ten slices** - every response, request
> body, list parameter, the page envelope and the error document of `src/shared/api`. A vitest guard
> (`generatedTypes.test.ts`) keeps it that way: what is left by hand is client-side and named there with its reason
> (section 5).

## 1. The pipeline

```
Java record --springdoc--> /v3/api-docs --OpenApiContractIntegrationTest--> backend/tms-api/target/openapi/tms-api.json
                                                                                  | npm run api:spec  (normalise)
                                                                                  v
                                                                      openapi/tms-api.json        <- VERSIONED
                                                                                  | npm run api:types (openapi-typescript)
                                                                                  v
                                                       frontend/tms-web/src/shared/api/api.gen.ts <- VERSIONED, never edited
                                                                                  | alias in the module's *Api.ts
                                                                                  v
                                                       export type ZoneView = Schemas['ZoneView']
```

The snapshot is versioned on purpose: the frontend build never needs the backend, Docker or a database. The
price is that somebody refreshes it when a record changes - which is what the two CI checks enforce.

## 2. What the contract said wrong, and where it was corrected

Everything was corrected in the backend, in `com.ebim.tms.shared.openapi`, and is pinned by
`OpenApiContractIntegrationTest`. Details and numbers in ADR-049.

| Defect | Correction | Pinned by |
|---|---|---|
| 88 classes shared 33 schema names; 55 schemas overwritten | `springdoc.use-fqn: true` + `UniqueSchemaNamesCustomizer` (nested records carry their enclosing class: `CodViewsOrderView`) | `oneSchemaPerClass`, `UniqueSchemaNamesCustomizerTest` |
| `CompanyScope` / integration principal / GPS caller as query parameters; on 25 multipart uploads, as the body (file missing) | `ServerResolvedArgumentsCustomizer`: types supplied by TMS's own argument resolvers are ignored; `X-Company-Id` declared where missing | `serverResolvedArgumentsAreNotParameters` |
| `JsonNode` published as the Jackson class | "any JSON value" (`OpenApiConfig.anyJson`) | `jsonNodeIsAnyJson` |
| Every property optional, none nullable | `@DeclaredNullability` + `@Nullable` (opt-in per response record) | `declaredNullability`, `noSchemaIsTypedNull` |
| A record springdoc cannot introspect is only logged ("Graceful exception occurred") and published as `{}` | the record is fixed; the build fails instead of the type going empty | `noSchemaIsEmpty` |
| A request record: every component optional and none nullable, so a client could not write `"carrierId": null`; a primitive optional although Jackson 3 refuses it absent | an unmarked record is published by Bean Validation: what it demands is required, the rest `[T, "null"]`, a primitive required (`DeclaredNullabilityModelConverter.admitNulls`) | `optionalRequestPropertiesAcceptNull` |
| A list's filters and page published as two object parameters (`filter`, `pageQuery`) no client can send | `QueryObjectsCustomizer` spreads each into its query parameters (springdoc's `default-flat-param-object` also flattened `GET /me`'s principal and dropped 22 uploads' file) | `queryObjectsAreFlattened` |
| No error declared; the frontend's list of codes three behind `ProblemType` | `ProblemResponsesCustomizer`: schema `ApiProblem` (`code` = `ProblemType`), response `Problem`, the `default` of every operation | `errorsAreProblemDocuments` |
| The page envelope's fields optional | `PageResponse` (and `SystemInfoResponse`) marked `@DeclaredNullability` | `pageEnvelopeIsDeclared` |

**Nullability in TMS.** Jackson keeps null keys (default inclusion), so in a record marked
`@DeclaredNullability`:

| Component | Published | TypeScript |
|---|---|---|
| no `@Nullable` | required | `field: T` |
| `@Nullable` (`org.jspecify.annotations.Nullable`) | required, `[T, "null"]` | `field: T \| null` |
| `@Nullable` under `@JsonInclude(NON_NULL)` | optional | `field?: T` |

A figure the record derives in a `getX()` or `isX()` of its own (`TripRouteMetrics.isComplete()` -> `complete`) is
serialised too, so it follows the same table: the `@Nullable` goes on the method.

A record without the mark - a request body, above all - is published by Bean Validation: what `@NotNull`,
`@NotBlank` or `@NotEmpty` demands is required, every other component is optional **and** `T | null` (Jackson binds an
absent component and a null one alike), and a primitive is required, since Jackson 3 refuses it null or absent.

`BigDecimal` is a JSON number in TMS and is published as `number` (unlike WMS, which sends it as a decimal string).

## 3. Commands and checks

Run from `frontend/tms-web`.

| Command | What it does | Needs |
|---|---|---|
| `cd ../../backend/tms-api && ./mvnw test -Dtest=OpenApiContractIntegrationTest` | writes `backend/tms-api/target/openapi/tms-api.json` (the full `verify` writes it too) | JDK 21 + Docker |
| `npm run api:spec` | normalises that file into `openapi/tms-api.json` | the line above |
| `npm run api:types` | `openapi/tms-api.json` -> `src/shared/api/api.gen.ts` | `npm ci` |
| `npm run api:spec:check` | fails if the snapshot is not what the backend generated | the test above |
| `npm run api:check` | fails if `api.gen.ts` is not what the snapshot gives | `npm ci` |

In CI (`.github/workflows/ci.yml`, mirrored by `scripts/ci/local-ci.sh`): `api:spec:check` runs in the backend
job right after `./mvnw verify`; `api:check` runs in the frontend job before the typecheck. Generation is
deterministic (two runs of the test give the same snapshot byte for byte) and `openapi-typescript` takes under a
second.

**Generate from a clean compile.** An IDE that compiles into `backend/tms-api/target` writes class files even for a
source `javac` refuses (`@Nullable java.time.LocalDate` instead of `java.time.@Nullable LocalDate`, a missing import),
and Maven then finds "nothing to compile": the tests pass and the contract comes out of the wrong classes. Run
`./mvnw clean test-compile` before generating, with the IDE closed or in a copy of the repository if it keeps
rewriting `target`. CI always compiles from scratch.

### When a record changes

1. Change the Java record. If it is marked `@DeclaredNullability`, decide the `@Nullable` of a new component; if it
   is a request, decide its Bean Validation (`@NotNull`...): that is what the contract publishes as required.
2. Run the integration test (table above), then `npm run api:spec` and `npm run api:types`.
3. `npm run typecheck`: what breaks is what the screens must look at.
4. Commit the three together: the record, `openapi/tms-api.json` and `api.gen.ts`.

## 4. How a type is migrated

The exported name does not change - no screen touches its import. The interface becomes an alias:

```ts
import type { Schemas } from './schemas'

export type VehicleView = Schemas['VehicleView']
export type VehicleAvailabilityStatus = Schemas['VehicleView']['availabilityStatus']
export type VehicleBodyType = NonNullable<Schemas['VehicleTypeView']['bodyType']>
```

Per record:

1. Mark the response record `@DeclaredNullability` and put `@Nullable` where the column admits null or the mapper
   can produce null (read the record's `from(...)`, not only the column). Two traps:
   - a view built after `save(...)` without a flush has no `createdAt`/`updatedAt` yet: a create must use
     `saveAndFlush`;
   - an import preview shows rejected rows too, so what makes a row valid may be null there.
2. Regenerate (section 3) and replace the interface with the alias.
3. `npm run typecheck` and the module's tests. What appears is information: usually a fixture that omitted a field
   the backend always sends.
   A record that is both the request body and the answer is marked only if a null in the body is refused;
   otherwise it is split in two (`DriverAppSettingsRequest` / `DriverAppSettingsView`).
4. A union of states is written as `Schemas['X']['field']` (or `NonNullable<...>` when the field is nullable),
   never retyped. If the record publishes a `String` that only takes known codes, give it an enum in the backend
   first (same JSON) - otherwise the contract cannot publish the union. A list of labels that must cover the
   whole union says so to the compiler: `{ ... } satisfies Record<AuditAction, string>` (`lib/enums.ts`).
5. A generic envelope is published once per use (`ImportReportCarrierImportPreview`...). The frontend's generic
   takes one of them and opens the generic part: `Omit<Schemas['ImportReportX'], 'items'> & { items: T[] }`.
6. A `Map` keyed by an enum is published with free keys (`{ [key: string]: number }`): OpenAPI has no closed form
   the generator reads. When the backend fills every key, the alias closes them with the generated enum:
   `Omit<Schemas['KpiShipmentsView'], 'byStatus'> & { byStatus: Record<TripStatus, number> }`.
7. Giving a `String` an enum in the backend: search for the comparisons with a literal too.
   `"LIVE_POSITION".equals(next.etaBasis())` still compiles when `etaBasis()` returns an enum, and is always false.
   And if the enum lands on an entity column (`@Enumerated`), the column needs a single-column `CHECK`
   (`PersistedEnumConstraintTest`): run `com.ebim.tms.database.*`. When the value is read by hand
   (`Enum.valueOf(rs.getString(...))`), a value the column admits and the enum lacks becomes a 500: add the pair to
   `HandReadEnumConstraintTest`, which compares the enum with the column's `CHECK`.
8. What the portal keeps on the phone (ADR-019: the trips in IndexedDB, 30 days) may have been written by an older
   version, so a field the server always sends can be missing there. The alias names those fields and nothing else -
   `AbsentInOldCopies<Schemas['PortalStopView'], 'orders' | 'collectionTasks'>` (`portalApi.ts`) - and the compiler
   keeps asking for `?.` or `??`. **A field added to a portal trip record goes into that list**; a view that is never
   kept (invoices, «Mi caja», the route) takes the plain alias.
9. A record's `isX()` / `getX()` method is serialised, so the contract publishes it as a field: `CrossCheck.isProblem()`
   is `problem`, `MasterMatch.isResolved()` is `resolved`. A fixture needs it; a method that is only for Java takes
   `@JsonIgnore` (`MappingIssue.blocking()`, `RowIssue.isError()`).

### First slice (2026-12-18)

| Exported type (unchanged name) | Schema | What really changed |
|---|---|---|
| `ZoneView` | `ZoneView` | nothing |
| `CarrierView` | `CarrierView` | `paymentTermsDays` required (the backend always sends it) |
| `VehicleView`, `VehicleAvailabilityStatus` | `VehicleView` | nothing |
| `VehicleTypeView`, `VehicleBodyType` | `VehicleTypeView` | `loadFloorFillFactor`, `fuelType`, `emissionFactorKgCo2ePerKm` required |

Six types, no screen import touched, typecheck and the 201 tests of `pages/fleet`, `pages/masters` and
`shared/api` green.

### Second slice (2026-12-21): the rest of fleet and master data

55 types in 15 modules; no exported name changed and no screen was touched.

| Module | Types | What really changed |
|---|---|---|
| `driversApi` | `DriverView`, `DriverLicenseStatus`, `DriverLinkedUser` | `linkedUser` required (null when there is none) |
| `locationsApi`, `originsApi`, `destinationsApi` | `LocationView`, `LocationType`, `LocationRole` | `contactEmail`, `geoSource`, `geoPrecision`, `geocodedAt` required |
| `geocodingApi` | the candidate, the preview, the bulk report and their unions | nothing |
| `routesApi` | `RouteView`, `RouteDetailView`, `RouteStopView`, `RouteStopOptimizationView` | nothing |
| `frequenciesApi`, `locationFrequenciesApi` | `FrequencyView`, `WeeklyRuleView`, `FrequencyExceptionView`, `LocationFrequencyView`, `EligibilityView` | nothing in the type; the create of a location frequency answered `createdAt: null` (fixed in the backend) |
| `materialProfilesApi`, `numberingApi` | `MaterialProfileView`, `StackMode`, `OrderTypeView`, `OriginShipmentNumberingView` | nothing |
| `importApi` and the four import previews | `ImportReport<T>`, `ImportIssue`, `ImportOutcome`, `ImportFormat`, `*ImportPreview` | `code`, `name`, `type`, `businessName`, `licensePlate` may be null on a rejected row |
| `fleetAvailabilityApi` | `UnavailabilityView`, `UnavailabilityReason`, `DriverShiftView` | nothing |
| `fleetDocumentsApi` | the document, the finding, the summary, the policy and their unions | `AgeingBucket.bucket` was a `String` in the backend: now the enum `AgeingRange`, same JSON |
| `workAssignmentsApi` | `WorkAssignmentView`, its trips, conflicts, status and `ResourceRejectionReason` | `blocking` required |

### Third slice (2026-12-21): configuration and administration

66 types in 14 modules; no exported name of a response changed.

| Module | Types | What really changed |
|---|---|---|
| `administrationApi`, and the settings types of `costToServeApi`, `trackingLinksApi`, `rescheduleApi`, `collectionTasksApi`, `driverAppApi` | company settings and profile, load geometry, administered users, roles, cash on delivery, redelivery, driver app | five fields of the settings, two of the load geometry and `RoleView.scopeLevel` were `String` in the backend: now enums. `DriverAppSettingsChanges` is the body, where a setting left out keeps its value |
| `meApi` | `MeView`, `CompanyAccessView`, `OperationalStatusView`, `OrganizationView`, `UserView` | what an older backend did not send is required now. The portal's offline copy of `/me` may still come from an older version: recent fields keep being read with `?.` |
| `integrationsApi` | credentials, inbox, webhooks, deliveries, health | nothing |
| `gpsProvidersApi` | connection, secret, devices | `provider`, `lastPollStatus` (new enum `GpsPollStatus`) and `errorKind` were `String` in the backend |
| `orderConnectorsApi` | connector, events, test, poll result, source | `type`, `status`, `sapb1Document` (new enum `SapB1Document`), `connectorType` and `lastStatus` were `String` |
| `trackingWidgetApi` | `TrackingWidgetView` | nothing |
| `customerNotificationsApi` | policies, history, contact, survey summary and their unions | `body` may be null (a message still queued or skipped). `provider` and `emailProvider` are the name of the deployment's adapter: text on purpose |
| `notificationsApi` | the bell | nothing |
| `auditApi` | `AuditEventView`, `AuditAction`, `AuditAggregateType` | the hand-written lists had 33 of 92 actions and 16 of 31 record types: the filters of «Auditoría» could not ask for the others, and 38 actions and 11 record types showed their raw code. Both filters come from `lib/enums.ts` now, and a missing label does not compile |

### Fourth slice (2026-12-21): read-only reports

72 types in 9 modules, plus `TripStatus` in `planningApi`; no exported name changed and no screen was touched.

| Module | Types | What really changed |
|---|---|---|
| `reportingApi` | the KPI report and its sections | `finance` required (null without `settlement.accrual:read`) |
| `carrierScorecardApi` | the scorecard, its figures and the trips behind a row | nothing |
| `driverScorecardApi` | the same, per driver | a failure reason was a `String` in the backend: now `TripExceptionType` |
| `emissionsApi` | the footprint of a trip and of a period | `basis` was a `String`; `shipmentNumber` and `weightKg` are never null |
| `costToServeApi` | the report and a trip's allocation | `groupBy`, `basis`, `costSource`, `trigger` and the reasons were `String` |
| `executionReviewApi` | a trip's review, the findings, the summary, the locations | `type`, `severity`, `quality` and `tripStatus` were `String` (new enums `ExecutionFindingType`, `ExecutionFindingSeverity`); `analyzedAt` is never null; `countsByType` carries every type |
| `liveFleetApi` | the live map and an open trip | `vehicleHasGps`, `stoppedSince`, `stoppedMinutes` required; the statuses and `etaBasis` (new enum `LiveFleetView.EtaBasis`), `etaSource` were `String` |
| `shipmentTrackingApi` | the dispatched shipments, their stops and the totals | `deliveredCount`, `rejectedCount`, `notDeliveredCount` of a stop required; `dispatchVerification` and `executionStatus` were `String` |
| `trackingApi` | where a shipment is | nothing. `status` stays text: the tracking module reads it through a port and does not know planning's enum |

The control tower stays for the planning slice: its rows embed `TripView`.

### Fifth slice (2026-12-21): orders

57 types in 7 modules: everything the `orders` module serves. No exported name changed and no screen was touched.

| Module | Types | What really changed |
|---|---|---|
| `ordersApi` | the order, its lines, geometry and attempts, the status counts, the file import | the split, the geometry, the route, the zone and `attempts` of a list row are required, and the figures are never null; a detail no longer claims the route and zone only a row carries; `counts` carries every status |
| `schedulingApi` | the board, its summary, the reasons, the bulk release, the holds | `attempts` required; the `status` of a bulk item was a `String` |
| `rescheduleApi` | the history, the bulk result, the redelivery preview | `reasonCode` of the history was a `String`; the bulk item carries an `outcome` the type did not have |
| `cashOnDeliveryApi` | the order's terms only | `source` was a `String` |
| `logisticsDocumentsApi` | the documents of an order and of a trip | `documentType` was a `String` (new enum `LogisticsDocumentType`); `fiscal` is never null: without fiscal data every field in it is |
| `trackingLinksApi` | the links and the public page | `createdBy` **can** be null (a link TMS issued for a customer message) and the type said it could not; `issuedFor` was missing; `state`, the steps and `basis` were `String` |
| `trackingWidgetApi` | the result of a lookup | nothing |

`ReleaseRefusal` stays hand-written: it is the extension of a problem detail, which the contract does not describe.
«Cobranza en ruta» (the rest of `cashOnDeliveryApi`) goes with planning, which serves it.

### Sixth slice (2026-12-21): planning

106 types in 10 modules: what the office reads of planning. The carrier portal, served by the same module, is the
seventh slice. No exported name changed.

| Module | Types | What really changed |
|---|---|---|
| `planningApi` | the run, the trip with its stops, assignments, timeline, exceptions, deliveries, capacity and route, the automatic proposal | the load geometry, the contact, `lines`, `compliance`, `distanceToStopKm`, `videoCount`, `stops` and `origin` required; `pricing.reason` lacked `OWN_FLEET_NOT_COSTABLE` and `pricing` the trips costed as own fleet; the KPIs claimed `plannedRatePercent` and `kilometresPerPlannedOrder`, which the backend never sent; `bindingDimension` and the reason of an unplanned order were `String` (new enum `BindingDimension`) |
| `routeOptimizationApi`, `dynamicPlanningApi` | the sequence proposal, the comparison of engines, the re-plan on the road, the urgent insertion | `lastChange.source` lacked `DRIVER` (ADR-045); the `id` of the starting point **can** be null (the truck's own position is no master); the blocked reasons include `GOODS_NOT_ON_BOARD`, which only the apply uses (the options are computed with the goods on board); statuses, provenance and reasons were `String` |
| `controlTowerApi` | the overview, its panels, the board | `tripNumber` of a blocker is never null. The type of an advisory stays open: an unknown one is still painted |
| `tendersApi` | the tender and the waterfall | `autoAdvance` required |
| `warehouseApi` | the warehouse's dispatch documents and milestones | `actualDispatchAt`, `externalSource` and `externalReference` are never null; the trailer and the footprint required; outcome, match and milestone were `String`. The code and the severity of a discrepancy stay text: that catalogue grows |
| `fleetSimulationApi`, `drivinComparisonApi` | the simulator and the comparator | `baselineId` is never null; `invalidReason` was a `String` (14 reasons) |
| `cashOnDeliveryApi`, `collectionTasksApi` | «Cobranza en ruta», the hand-overs, the collection tasks | `tasks` of a row and `flaggedCollections` of a total were missing; a hand-over in the report may be `REJECTED`; what V98 added is required; kind, source, status and document type were `String` |

`priority` stays text: it belongs to orders and planning reads it through a port. The bodies stay hand-written, and with
them the unions only a body uses (`SequenceSource`, `PlanningEngineName`, `FleetScenarioKind`).

### Seventh slice (2026-12-21): the carrier portal and the driver app

74 types in 5 modules. No exported name of a response changed. The fields added to a trip since V69 are always sent by
the server and stay optional here because of the copies kept on the phone (rule 8 above).

| Module | Types | What really changed |
|---|---|---|
| `portalApi` | the trips, the stops with their orders, documents, deliveries, collections and incidents, the start of a trip, «Mi caja», the carrier's invoices | the assigned amounts of an order, `recordedAt` of a delivery, the kilometres of a route change, `description` of an invoice line, `sequence` of a stop and `handover` of a currency in «Mi caja» are never null; the status of a trip, the document type, the charge code, the source of a collection, the type and the status of a collection task and the status of a hand-over were `String` |
| `documentDeliveriesApi` | the office's monitor of documents: row, detail, events, evidence, totals | `documentType`, `tripStatus` and `inconsistency` were `String` |
| `driverRouteApi` | the route of a trip, the preview of a new order, the proposals the office answers | `start` of a preview was missing; an ETA always carries arrival, departure and source; the reorder blockers, `basis` and the outcome were `String` |
| `driverAppApi` | the chat, the load check, the location proposals | nothing |
| `settlementApi` | `WithholdingView` and `ReportedWithholding` only: the portal's invoices share them | the label, the base, the rate and the computed amount are never null; `computedAmount` and `overrideReason` required |

The answer of `POST /portal/devices` is not marked: no screen reads it.

### Eighth slice (2026-12-21): settlement

97 types in 6 modules. No exported name changed. What nobody used was removed: the types `FiscalSettingsView` and
`LineExpectedBasis`, and three lists of `ratesApi` (`RATE_COMPONENTS`, `COST_QUANTITY_SOURCES`,
`COST_COMPONENT_REASONS`). The lists the filters use stay as arrays typed with the generated union.

| Module | Types | What really changed |
|---|---|---|
| `settlementApi` | the invoice (row and detail), its lines, match, discrepancies, approvals and fiscal block, the tax regime, the tolerance policies | the row claimed an `onHoldReason` only the detail sends; the detail lacked `scheduledPaymentDate`; `fiscal`, `paidAmount`, `documentKind` and the penalty fields of a line are always sent; the total withheld, the regime's default country and its electronic validation are never null; regime, document kind, tax-id rule, withholding kind and base and electronic validation were `String` in the backend |
| `payablesApi` | the payable, its payments and requests, due dates, aging, summary | the total withheld is never null; the aging sends every bucket (new enum `AgingBucket`) |
| `accrualApi` | accruals, movements, aging, trips without accrual, the journal, the sweep, the GL accounts | **the journal was published as "any object"**: `GET /settlement/accruals/journal` now declares its JSON and its CSV; `shipmentNumber` of an unaccrued trip is never null, `failed` of a sweep and `withholdingKind` of an account are always sent; status, basis, movement, source, trigger, reason and GL concept were `String` |
| `claimsApi` | the claim, its draft, the overview, the suggested penalties, the incident centre | the status of the invoice that recovers a claim was a `String` |
| `ratesApi` | the rate card, the cost of a trip and its lines | nothing |
| `ownFleetCostingApi` | the cost profile, the quote and its lines | the rate of a line is never null; its status, its unit and the scope of the profile were `String` |

Text on purpose: `type` and `status` of the incident centre (a trip's incident and a claim share the column) and
`deliveryResult` / `exceptionType` of a claim's draft (planning's, read through a port).

### Ninth slice (2026-12-21): intelligence and AI, the smart import and dock appointments

86 types in 5 modules. No exported name changed. The lists of dock appointments stay as arrays typed with the
generated union (the drawers and `appointmentStatus.test.ts` use them).

| Module | Types | What really changed |
|---|---|---|
| `intelligenceApi` | AI settings, the copilot's briefing and findings, the discrepancy explanation, «Pregúntale al TMS», the document reader and its cross-checks, address normalisation and the AI geocode, order intake, the driver's problem assistant | the confidence and urgency a model gives were `String` (new enum `AiConfidence`; anything else still reads as `LOW`), and so was a reading's warning code (`DocumentExtractionView.WarningCode`); a finding and its items always carry a `link` and the items `factors`; a cross-check's `field` and the explanation's `currency` are never null; the explanation's `type` is the discrepancy type; a material candidate may have no `name`; `problem` (cross-check) and `resolved` (master match) were published and missing; the AI geocode's `reason` is the verdict |
| `aiHubApi` | the hub, its capabilities, usage and switches, the insights, the value report, the hub settings, the proactive scan | **the hub settings were both the request body and the answer**: the answer is now `AiHubSettingsView` / `AiValueAssumptionsView`, the body keeps admitting gaps; `featureSwitches` is always sent; an insight's `link` is never null; a capability's kind, a metric's unit and an insight's severity were `String` (new enums `CapabilityKind`, `ValueUnit`; `FindingSeverity`) |
| `delayRiskApi` | the trips and stops at risk, their factors, the model, the fit, the backtest and its calibration | `shipmentNumber` of a trip is never null |
| `smartImportApi` | the analysis, its columns, mapping, issues and rows, the commit report | a mapping or row issue's severity, a row's status, a duplicate's kind, a row's geocoding plan, a commit row's outcome and a field's unit were `String` (new enums `IssueSeverity`, `RowStatus`, `PreviewRow.Duplicate.Kind`, `PreviewRow.Geocode.Plan`, `SmartImportCommitReport.Outcome`, `QuantityUnit`) |
| `appointmentsApi` | the appointment, the dock and its hours, the blocks | nothing |

Text on purpose: a capability's `code` and `reason`, an insight's `kind`, a value metric's `code` and
`unavailableReason`, a cross-check's `code`, a finding item's `kind`, a column's `shape` (catalogues that grow, worded
by code with a fallback); the smart import's `aiStatus` (`AiNarrationStatus` plus `NOT_REQUESTED` / `NOT_PERMITTED`);
the driver assistant's `category` and `allowed` (the portal's own catalogues); the delay risk's `tripStatus` and
`executionStatus` (planning's, read through a port). The copilot keeps its fallback for a finding code it does not know
yet: a page loaded before a deploy can meet one.

### Tenth slice (2026-12-21): requests, list parameters, errors and the page

130 declarations in 56 modules, after the three corrections of the contract in section 2. No exported name was
removed or renamed; four are new (`Query` and `ApiPath` in `schemas.ts`, `RedeliveryModeView` and
`OrderRedeliverySettings` in `rescheduleApi.ts`).

**How each is typed:**

```ts
// a request record: an alias, like a response
export type VehicleRequest = Schemas['VehicleRequest']

// a String the service checks against a catalogue: text in the contract, narrowed to the enum published elsewhere
export type RescheduleRequest = Omit<Schemas['RescheduleRequestsRescheduleRequest'], 'reasonCode'> & {
  reasonCode: RescheduleReasonCode
}

// a body built in the call: checked where it is written
body: { releaseReason, version } satisfies Schemas['ReleaseHoldRequest'],

// a list's parameters: the operation's query, by the path the client calls, plus what only the client carries
export type VehicleListParams = Query<'/fleet/vehicles'> & { companyId: string; signal?: AbortSignal }

// a subset of an enum the client offers: the list is checked against the contract
export const DRIVER_UNAVAILABILITY_REASONS = [
  'ABSENCE', 'HOLIDAY', 'TRAINING', 'MEDICAL', 'OTHER',
] as const satisfies readonly UnavailabilityReason[]
```

`Query<P, M = 'get'>` (`schemas.ts`) reads `paths['/api/v1' + P][M]`'s query parameters; it is `never` for an
operation with none, so a mistyped path does not pass for an empty query. The operation ids are not used: springdoc
numbers them (`list_20`) and they move when a controller is added. A form state that needs every field present gets a
type of its own over the request (`PolicyDraft` in `CustomerNotificationPolicyDrawer`), not a looser request.

| What | Types | What really changed |
|---|---|---|
| request bodies | 76 aliases (62 bodies a client function takes, 14 nested records: an order's lines, a route's stops, a claim's lines...), 14 body parameters typed inline before, 41 bodies built inline now `satisfies` | the field notes moved into the type's comment; eight fields the backend takes as text (`reasonCode`, `acceptedMethods`, `documentType`, `provider`, `type`, `sapb1Document`, an AI turn's `role`, `source` of a sequence) are narrowed in the alias; the redelivery mode's two answers (`{ redeliveryMode }` written inline) are aliases now |
| list parameters | 38 aliases over `Query<...>`, and the two inline ones of the integration inbox and the webhook deliveries | none of them had a filter the contract lacks. A filter the screens hold as `''` («todos») keeps it in the alias; a value sent as `null` is now `undefined` (both were left out of the URL) |
| errors | `ProblemCode`, `ProblemFieldError`, `ProblemDetails` (`httpClient.ts`) | three codes were missing: `issuer-tax-id-mismatch`, `payment-exceeds-balance`, `payment-currency-mismatch` - their message was the generic one. `problemMessages.ts` maps every code (`Record<ProblemCode, string>`), so a new one does not compile without its text. `ProblemDetails` stays `Partial` with an open `code`: a proxy or another version of the server may answer |
| the rest | `PageResponse<T>`, `SystemInfo` (`commit` was missing), `IncidentStatusGroup`, `ShipmentDocumentsFilter`, `FleetScenarioKind`, `SequenceSource`, `PortalPositionInput`, `DocumentExtractionContext`, three lists checked with `satisfies` | nothing |

## 5. What stays by hand, and what is still open

`src/shared/api/generatedTypes.test.ts` reads every exported type of `src/shared/api` and fails on one that does not
come from the contract - an alias of `Schemas[...]` or `Query<...>`, or a type built on one that does
(`OrderView['status']`, `Omit<...> & { ... }`, a list `as const satisfies readonly X[]`) - unless it is named in its
`CLIENT_ONLY` list with the reason. Today that list holds:

- the client's own: `RequestOptions`, `DownloadedFile`, `ConnectivitySnapshot`, `DispatchAction`, `ApiPath`, and
  `PortalStopTransition` (a segment of the path, not a body);
- texts the contract does not close: `PlanningEngineName`, `ExecutionSummaryGroupBy`, `DiscrepancySeverity`,
  `MaterialProfileSortKey`;
- the multipart forms that carry files and are kept in the offline queue (`MessageInput`, `LoadCheckInput`,
  `LoadCheckDiscrepancyInput`, `PortalReportInput`, `PortalDeliveryInput`, `PortalCollectionInput`) and the options
  of two uploads (`AnalyzeOptions`, `DrivinComparisonOptions`): springdoc publishes a multipart operation's text parts
  as query parameters (Spring binds an `@RequestParam` from either), and their names are pinned by each builder's
  test;
- `ReleaseRefusal`: the extension members of the release gate's 409, which the contract does not describe.

A new type of the API is an alias; a new client-side type goes into `CLIENT_ONLY` with its reason, and the list
fails when a name in it no longer exists or has become generated.

Still open, none of them a hand-written type: a typed client over `paths` (an `apiRequest` that takes the path and
infers the body and the answer); declaring `produces` on the 507 success responses published as `*/*`; typing the
multipart text parts from `Query<P, 'post'>`; and publishing the release gate's 409 as `allOf` of `ApiProblem` and its
extension. The contract has 446 paths, 525 operations and 697 schemas.

### How the work was sliced

From the most isolated and stable to the most cross-cutting, one module per slice:

1. ~~**Rest of fleet and master data**~~ - done, second slice (section 4).
2. ~~**Configuration and administration**~~ - done, third slice (section 4).
3. ~~**Read-only reports**: KPIs, scorecards, emissions, cost to serve, execution review, live map, shipment
   tracking~~ - done, fourth slice (section 4).
4. ~~**Orders**: orders, scheduling and holds, reschedule and redelivery, cash-on-delivery terms, documents,
   tracking links~~ - done, fifth slice (section 4).
5. ~~**Planning**: runs, trips, stops, the control tower, proposals, tendering, sequence optimisation, «Cobranza en
   ruta»~~ - done, sixth slice (section 4).
6. ~~**The carrier portal and the driver app**: `portalApi`, `documentDeliveriesApi`, `driverRouteApi`, the rest of
   `driverAppApi`~~ - done, seventh slice (section 4).
7. ~~**Settlement**: invoices, payables, accruals, claims, taxes, rates~~ - done, eighth slice (section 4).
8. ~~**Intelligence and AI** (`intelligenceApi`, `aiHubApi`, `delayRiskApi`), the smart import (`smartImportApi`) and
   dock appointments (`appointmentsApi`)~~ - done, ninth slice (section 4).
9. ~~**Requests, list parameters, errors and the page**~~ - done, tenth slice (section 4).
