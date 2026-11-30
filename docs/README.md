# TMS by EBIM - documentation

| Directory | Contents |
|---|---|
| `product/` | What the product can be sold and demonstrated as doing today, what it cannot, and how to run a demo. **Start here if you are preparing a customer conversation.** |
| `architecture/` | Architecture of record, ownership matrix and ADRs. **Read before changing schema, security or module boundaries.** |
| `database/` | Schema notes, tenancy model and migration conventions |
| `api/` | HTTP contract: base path, company scope header, error format, paging |
| `domain/` | Business contracts per module: lifecycles, planning rules, capacity semantics, imports, audit trail |
| `integrations/` | Inbound (machine-to-machine intake) and outbound (shipment pull/change feed) contracts, Google Maps configuration |
| `security/` | Security baseline, authentication and authorization model, and the review record |
| `development/` | Working rules for a developer machine. **Read `DATABASE_SAFETY.md` before starting the backend for the first time.** |
| `performance/` | Measured query-shape and query-count baseline against the design target |
| `reviews/` | UX/UI audits and their remediation records |
| `overnight/`, `overnight-v3/`, `overnight-sellable-v4/`, `hardening-v4/` | Reports from the unattended build and hardening sessions, newest last. Each states what it measured itself rather than repeating the one before it. |

## Product and demo

Written for a customer conversation rather than for a change to the code. Every claim in them was
re-derived from the working tree, and the limitations are stated at the same volume as the
capabilities.

- [`product/SELLABLE_CAPABILITIES.md`](product/SELLABLE_CAPABILITIES.md) - what exists today, marked
  IMPLEMENTED / PARTIAL / ENVIRONMENT BLOCKED / FUTURE, with where each lives.
- [`product/DEMO_SCRIPT.md`](product/DEMO_SCRIPT.md) - a rehearsable end-to-end walkthrough, its
  setup, what to say, and what to do when something goes wrong.
- [`product/ARCHITECTURE_OVERVIEW.md`](product/ARCHITECTURE_OVERVIEW.md) - the summary for the
  technical person in the room.
- [`product/KNOWN_LIMITATIONS.md`](product/KNOWN_LIMITATIONS.md) - blockers, defects, gaps and scale
  ceilings, each with what closing it needs.
- [`roadmap/ROADMAP.md`](roadmap/ROADMAP.md) - **the product roadmap** (Spanish, 2026-10-18): H0 before
  production, H1–H2, out of scope and the shared EWM ⇄ TMS dependency table.
- [`product/ROADMAP_NEXT.md`](product/ROADMAP_NEXT.md) - older roadmap note, superseded by
  `roadmap/ROADMAP.md`; kept for what was declined.
- [`product/API_EXAMPLES.md`](product/API_EXAMPLES.md) - runnable inbound/outbound calls, no real
  secrets.
- [`product/demo-data/`](product/demo-data/) - **local/demo only** import fixtures.

## Start here

1. [`architecture/TMS_ARCHITECTURE_V1.md`](architecture/TMS_ARCHITECTURE_V1.md) - the V1 architecture of record.
2. [`architecture/OWNERSHIP_MATRIX.md`](architecture/OWNERSHIP_MATRIX.md) - who owns which concern.
3. [`architecture/ADR-001-layered-architecture.md`](architecture/ADR-001-layered-architecture.md) - React -> Spring Boot -> PostgreSQL.
4. [`architecture/ADR-002-migration-ownership-flyway.md`](architecture/ADR-002-migration-ownership-flyway.md) - Flyway owns application DDL.
5. [`architecture/ADR-003-multitenancy-company-scope.md`](architecture/ADR-003-multitenancy-company-scope.md) - Organization/Company tenancy.
6. [`architecture/ADR-004-application-schema-and-database-exposure.md`](architecture/ADR-004-application-schema-and-database-exposure.md) - the `tms` schema and the closed database exposure posture.

If an implementation must deviate from these documents, add a new ADR rather than
silently diverging.

## Database and security

7. [`database/DATA_MODEL.md`](database/DATA_MODEL.md) - schema of record and the tenancy design.
8. [`database/MIGRATION_STRATEGY.md`](database/MIGRATION_STRATEGY.md) - how migrations are written, tested and replayed.
9. [`security/RLS_STRATEGY.md`](security/RLS_STRATEGY.md) - database-level exposure decision and RLS posture.
10. [`security/SECURITY_BASELINE.md`](security/SECURITY_BASELINE.md) - the backend security model: JWT validation, identity and tenancy resolution, what is refused and with which answer.
11. [`security/AUTHORIZATION_MODEL.md`](security/AUTHORIZATION_MODEL.md) - permissions, roles, capabilities and how scope is resolved.

## API

12. [`api/API_CONVENTIONS.md`](api/API_CONVENTIONS.md) - the HTTP contract: `/api/v1`, the
    `X-Company-Id` company scope header, RFC 9457 errors, paging and sorting.

## Domain contracts

13. [`domain/ORDER_LIFECYCLE_V1.md`](domain/ORDER_LIFECYCLE_V1.md) - the four order states, what
    each transition requires and who may trigger it.
14. [`domain/PLANNING_MANUAL_V1.md`](domain/PLANNING_MANUAL_V1.md) - manual planning: runs, trips,
    stops, the order-to-trip assignment aggregate, eligibility, concurrency and state rules.
15. [`domain/CAPACITY_MODEL.md`](domain/CAPACITY_MODEL.md) - how weight/volume/pallet utilisation
    is computed, when it is live and when it is frozen, and why a null limit and a zero limit are
    different answers.
16. [`domain/ORDER_TOTALS_V1.md`](domain/ORDER_TOTALS_V1.md) - where an order's weight, volume and
    pallet figures come from, which of the lines and the sender's declaration wins, and why the
    browser may never send the effective totals.
17. [`domain/MASTER_DATA_OVERVIEW_V1.md`](domain/MASTER_DATA_OVERVIEW_V1.md) - orientation map of
    the master-data modules (Location, Zone, Route, Carrier, Vehicle, Vehicle Type) and how a
    master gets created.
18. [`domain/IMPORT_FLOW_V1.md`](domain/IMPORT_FLOW_V1.md) - the bulk spreadsheet import flow for
    orders and master data: dry-run/apply, idempotency, batch records, audit trail.
19. [`domain/AUDIT_TRAIL_V1.md`](domain/AUDIT_TRAIL_V1.md) - the append-only business audit trail
    (`tms.audit_event`): what is recorded, the `AuditRecorder` module-boundary port, append-only
    enforcement, metrics.
20. [`integrations/INBOUND_API_V1.md`](integrations/INBOUND_API_V1.md) - machine-to-machine intake
    of Locations and Transport Orders: credentials, idempotency, the integration inbox.
21. [`integrations/OUTBOUND_SHIPMENT_V1.md`](integrations/OUTBOUND_SHIPMENT_V1.md) - machine-to-
    machine read access to confirmed shipments and the change-feed outbox.
22. [`integrations/GOOGLE_MAPS.md`](integrations/GOOGLE_MAPS.md) - the browser-side Google Maps
    integration: configuration, key restrictions, graceful degradation with no key.

The domain directory holds more contracts than are numbered above - execution, proof of delivery,
tracking, tendering, rates, alerts, reporting, drivers and SaaS administration each have one. Read
[`domain/MASTER_DATA_OVERVIEW_V1.md`](domain/MASTER_DATA_OVERVIEW_V1.md) first for the map, and the
directory listing for the rest; they are named after the feature they describe.

## Working on a developer machine

- [`development/DATABASE_SAFETY.md`](development/DATABASE_SAFETY.md) - which database the backend is
  about to migrate, the guard that refuses a non-local one on the `local` profile, and what to do if
  you think a shared project was already touched.
- [`development/OBSERVABILITY.md`](development/OBSERVABILITY.md) - what the application already
  tells you about itself: health, build info, the business counters, and the correlation id that
  ties a log line, an error document and an audit entry together.

## Review records

23. [`security/SECURITY_REVIEW.md`](security/SECURITY_REVIEW.md) - what was checked in the Step 12
    security review, what was found and fixed, and the gaps deliberately left open.
24. [`performance/PERFORMANCE_BASELINE.md`](performance/PERFORMANCE_BASELINE.md) - measured query
    shape and query count against 10,000+ orders/day, and the accepted scale ceilings.
25. [`overnight/TEST_EVIDENCE.md`](overnight/TEST_EVIDENCE.md) - the Step 13 verification record:
    exact commands, test counts, migration replay, the eleven-step API smoke flow, tenant
    isolation, repository hygiene, and what was blocked and why.
26. [`overnight/FINAL_REPORT.md`](overnight/FINAL_REPORT.md) - the Step 14 audit and morning
    handoff: what exists, what is scaffold, the module inventory, the data model, the security
    posture, the test and Git evidence, the P0-P3 findings and the recommended next work.
27. [`overnight/NEXT_STEPS.md`](overnight/NEXT_STEPS.md) - the short actionable roadmap with an
    acceptance gate per item.
28. [`hardening-v4/00_BASELINE.md`](hardening-v4/00_BASELINE.md) - what the Sellable V4 working
    tree actually did when it was first built and tested: the branch, the counts, and the nine
    backend failures and 130 frontend type errors that were found before anything was committed.
29. [`hardening-v4/FINAL_REPORT.md`](hardening-v4/FINAL_REPORT.md) - the hardening session's
    record: what was repaired, what was added, every gate re-run with real numbers, what is
    blocked by the environment, and what to do next.

Reports are listed oldest first. Where two disagree, the later one measured it again - see its own
statement of what it re-derived rather than assuming the earlier figure still holds.

## Informes de ejecución retirados de la raíz (2026-11-30)

Los 40 informes `TMS_*.md` que vivían en la raíz del repositorio (resultados de las noches
`TMS_OVERNIGHT_*`, de la fase 2 `TMS_PHASE2_*`, de QAS `TMS_QAS_*`, `TMS_ENTERPRISE_READINESS.md`,
`TMS_REMEDIATION_REPORT.md`, `TMS_RUNTIME_DIAGNOSIS.md` y `TMS_FINAL_*`) se retiraron del árbol: eran
registros de una corrida, no documentación viva. Algunos documentos de `docs/` los siguen citando
como fuente; se leen desde el historial, por ejemplo
`git show c8478be:TMS_QAS_RUNTIME_CERTIFICATION.md`.
