# ADR-042 - Order types and per-origin shipment numbering

- Status: Accepted (2026-12-01)
- Amends: V34 section 3 (one company prefix per document, installation-wide sequences)
- Migration: V94

## Context

V34 gave each company one order prefix and one shipment prefix. Two things a customer asked for
do not fit that:

1. The ERP already classifies its documents - sales order, transfer, return - and the TMS number
   should say which one it is (`PV-`, `TR-`, `DV-`), not one company-wide `TO-`.
2. A shipment is issued by a warehouse. Each origin wants its own series (`CAL-00000001` for CD
   Callao, `LUR-00000001` for CD Lurín), counted independently.

## Decision

1. **Order types** - `tms.order_type` (company, code, name, prefix, active), a master in «Maestros ›
   Tipos de pedido». The inbound API, connectors (`OrderIntakeCommand.orderType`) and the manual order
   form may name a type by code. A named type must exist and be active in the company, or the order is
   refused (400, `malformed-request`): a prefix nobody configured would hide an ERP mapping mistake.
   No type keeps the company prefix. The digits stay the installation-wide
   `tms.transport_order_number_seq`, so types never collide. `transport_order.order_type_id` records
   the type; changing it later never renumbers the order. The ERP's own number stays in
   `external_reference`.
2. **Per-origin shipment numbering** - `tms.origin_shipment_numbering` (planning module): an origin's
   prefix and its own counter, incremented with one `UPDATE ... RETURNING` under the row lock, so
   concurrent trips from one origin get consecutive, distinct numbers. The prefix lives here, not on
   `tms.location`: numbering shipments is planning's rule. An origin without a row keeps the company
   prefix and `tms.shipment_number_seq`. A prefix is unique per company and may not be the company's
   own shipment prefix (it would share digits with the global sequence). Renaming a prefix keeps the
   counter. Edited from «Maestros › Orígenes» through
   `GET|PUT /api/v1/planning/origin-shipment-numbering[/{originId}]`.
3. `tms.trip.shipment_number` is **unique per company** (was per installation): two companies may both
   issue `CAL-00000001`. Every lookup by shipment number (warehouse dispatch, tenders, tracking) was
   already company-scoped.
4. The warehouse's own dispatch code (SLS, ADR-013) is unchanged: it stays on the dispatch record and is
   never used as the TMS shipment number.

Permissions: no new one. Order types are read with `orders.order:read` or `masterdata.location:read`
and written with `masterdata.location:manage`; origin numbering likewise.

## Consequences

- Existing orders and trips keep their numbers; nothing is backfilled.
- The bulk order import does not take an order type yet (it keeps the company prefix).
- An origin's numbering cannot be removed once set (no DELETE grant); its prefix can be changed.
