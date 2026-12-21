# Frontend API types generated from the OpenAPI contract

> **Status (2026-12-21).** Phase 1 of EBIM guideline **F-02** ("types are generated, never written by hand"),
> decided in [ADR-049](../architecture/ADR-049-frontend-types-generated-from-openapi.md). Done: the contract
> corrected in the backend, versioned, the generation, both CI checks and **two slices**: all the responses of
> fleet and master data. Pending: the rest of the hand-written types (section 5).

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

**Nullability in TMS.** Jackson keeps null keys (default inclusion), so in a record marked
`@DeclaredNullability`:

| Component | Published | TypeScript |
|---|---|---|
| no `@Nullable` | required | `field: T` |
| `@Nullable` (`org.jspecify.annotations.Nullable`) | required, `[T, "null"]` | `field: T \| null` |
| `@Nullable` under `@JsonInclude(NON_NULL)` | optional | `field?: T` |

Responses only. `BigDecimal` is a JSON number in TMS and is published as `number` (unlike WMS, which sends it as
a decimal string).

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

### When a response record changes

1. Change the Java record. If it is marked `@DeclaredNullability`, decide the `@Nullable` of a new component.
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
4. A union of states is written as `Schemas['X']['field']` (or `NonNullable<...>` when the field is nullable),
   never retyped. If the record publishes a `String` that only takes known codes, give it an enum in the backend
   first (same JSON) - otherwise the contract cannot publish the union.
5. A generic envelope is published once per use (`ImportReportCarrierImportPreview`...). The frontend's generic
   takes one of them and opens the generic part: `Omit<Schemas['ImportReportX'], 'items'> & { items: T[] }`.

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

## 5. Plan for the rest

**Left:** about 717 exported types in 70 modules of `src/shared/api` (not all mirror a record: list parameters,
helpers and request bodies are among them). The contract has 446 paths, 525 operations and 713 schemas.

Suggested order - from the most isolated and stable to the most cross-cutting, one module per slice:

1. ~~**Rest of fleet and master data**~~ - done, second slice (section 4).
2. **Configuration and administration**: company settings, users and roles, webhooks, integration clients, GPS
   providers, tracking widget, notification policies.
3. **Read-only reports**: KPIs, scorecards, emissions, cost to serve, execution review, live map, shipment
   tracking.
4. **Orders**: orders, scheduling and holds, reschedule and redelivery, cash-on-delivery terms.
5. **Planning and the carrier portal**: runs, trips, stops, proposals, tendering, sequence optimisation.
6. **Settlement**: invoices, payables, accruals, claims, taxes.
7. **Integration, intelligence and AI** views.

Later phases: request bodies (Bean Validation already marks what is required); the generic `PageResponse<T>`
helper; a typed client over `paths`; and declaring `produces` on the 508 success responses published as `*/*`.
